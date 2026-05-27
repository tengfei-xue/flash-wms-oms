package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.wms.dto.StockReserveRequest;
import com.flash.wms.dto.StockReserveResponse;
import com.flash.wms.dto.inventory.ReserveLineItem;
import com.flash.wms.dto.inventory.StockReserveBatchRequest;
import com.flash.wms.dto.inventory.StockReserveBatchResponse;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.entity.WmsInventoryReserve;
import com.flash.wms.enums.ReserveStatus;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.mapper.InventoryReserveMapper;
import com.flash.wms.service.InventoryFlowService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 库存预占：可用转锁定，Redis 批量 Lua + DB 事务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockReserveService {

    private final InventoryMapper inventoryMapper;
    private final InventoryReserveMapper inventoryReserveMapper;
    private final InventoryFlowService inventoryFlowService;
    private final RedisStockService redisStockService;

    /**
     * 单笔预占，内部转为单条 batch
     */
    public StockReserveResponse reserveSingle(StockReserveRequest request) {
        StockReserveBatchRequest batch = new StockReserveBatchRequest();
        batch.setWarehouseId(request.getWarehouseId());
        batch.setOrderNo(request.getOrderNo());
        batch.setOrderId(request.getOrderId());
        ReserveLineItem line = new ReserveLineItem();
        line.setSkuCode(request.getSkuCode());
        line.setQuantity(request.getQuantity());
        line.setOrderItemId(request.getOrderItemId());
        batch.setLines(List.of(line));
        StockReserveBatchResponse batchResult = batchReserve(batch);
        StockReserveBatchResponse.LineResult first = batchResult.getLines().get(0);
        return new StockReserveResponse(
                batchResult.getWarehouseId(),
                first.getSkuCode(),
                first.getRemainingAvailable());
    }

    /**
     * 批量原子预占库存：orderNo 幂等（已存在 LOCKED 则直接返回）
     */
    @Transactional
    public StockReserveBatchResponse batchReserve(StockReserveBatchRequest request) {
        //保证幂等性：如果同一个orderNo已经预占过了（数据库里有LOCKED状态的记录），就抛出异常"订单已预占，请勿重复提交"，防止重复扣减库存。
        Long lockedCount = inventoryReserveMapper.selectCount(
                new LambdaQueryWrapper<WmsInventoryReserve>()
                        .eq(WmsInventoryReserve::getOrderNo, request.getOrderNo())
                        .eq(WmsInventoryReserve::getReserveStatus, ReserveStatus.LOCKED.name()));
        if (lockedCount > 0) {
            throw new BusinessException(ResultCode.DUPLICATE_REQUEST.getCode(), "订单已预占，请勿重复提交");
        }
        // 准备库存记录列表用于存储本次预占所涉及的SKU库存
        List<WmsInventory> inventories = new ArrayList<>();
        //遍历本次预占库存的所有的订单明细，检查每个SKU的可用库存是否足够
        for (ReserveLineItem line : request.getLines()) {
            // 首先根据仓库id和sku编号查找对应的库存记录
            WmsInventory inv = findInventory(request.getWarehouseId(), line.getSkuCode());
            // 判断可用库存是否小于该SKU预占数量
            if (inv.getAvailableQty() < line.getQuantity()) {
                throw new BusinessException(ResultCode.STOCK_NOT_ENOUGH.getCode(),
                        "SKU " + line.getSkuCode() + " 可用库存不足");
            }
            inventories.add(inv);
        }
        // 标记Redis操作是否成功
        boolean redisDone = false;
        try {
            // 首先尝试从Redis批量扣减可用库存
            redisStockService.batchDeductAvailable(request.getWarehouseId(), request.getLines());
            // Redis操作成功，标记redisDone为true
            redisDone = true;
            // 准备返回结果列表
            List<StockReserveBatchResponse.LineResult> lineResults = new ArrayList<>();
            for (int i = 0; i < request.getLines().size(); i++) {
                // 获取当前预占订单明细
                ReserveLineItem line = request.getLines().get(i);
                // 获取当前库存记录的副本
                WmsInventory before = copy(inventories.get(i));
                // 获取当前库存记录
                WmsInventory inv = inventories.get(i);
                // 扣减可用库存，增加锁定库存
                inv.setAvailableQty(inv.getAvailableQty() - line.getQuantity());
                inv.setLockedQty(inv.getLockedQty() + line.getQuantity());
                // 执行DB更新
                int updated = inventoryMapper.updateById(inv);
                if (updated == 0) {
                    throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), "库存更新失败，请重试");
                }
                // 记录库存流水
                inventoryFlowService.record(before, inv, "LOCK", request.getOrderNo(),
                        0, line.getQuantity(), -line.getQuantity(), "订单批量预占");
                // 记录预占记录
                WmsInventoryReserve reserve = new WmsInventoryReserve();
                reserve.setReserveNo("RSV" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase());
                reserve.setOrderId(request.getOrderId() != null ? request.getOrderId() : 0L);
                reserve.setOrderNo(request.getOrderNo());
                reserve.setOrderItemId(line.getOrderItemId());
                reserve.setWarehouseId(request.getWarehouseId());
                reserve.setSkuId(inv.getSkuId());
                reserve.setSkuCode(line.getSkuCode());
                reserve.setReserveQty(line.getQuantity());
                reserve.setReserveStatus(ReserveStatus.LOCKED.name());
                inventoryReserveMapper.insert(reserve);

                lineResults.add(new StockReserveBatchResponse.LineResult(line.getSkuCode(), inv.getAvailableQty()));
            }
            return new StockReserveBatchResponse(request.getOrderNo(), request.getWarehouseId(), lineResults);
        } catch (RuntimeException ex) {
            if (redisDone) {
                log.warn("DB 预占失败，补偿回滚 Redis: orderNo={}", request.getOrderNo(), ex);
                redisStockService.batchIncrAvailable(request.getWarehouseId(), request.getLines());
            }
            throw ex;
        }
    }

    /**
     * 根据仓库和SKU代码查找所对应的库存记录
     */
    private WmsInventory findInventory(Long warehouseId, String skuCode) {
        WmsInventory inventory = inventoryMapper.selectOne(
                new LambdaQueryWrapper<WmsInventory>()
                        .eq(WmsInventory::getWarehouseId, warehouseId)
                        .eq(WmsInventory::getSkuCode, skuCode));
        if (inventory == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "库存不存在: " + skuCode);
        }
        return inventory;
    }

    /**
     * 复制库存记录对象
     */
    private WmsInventory copy(WmsInventory source) {
        WmsInventory copy = new WmsInventory();
        copy.setId(source.getId());
        copy.setWarehouseId(source.getWarehouseId());
        copy.setSkuId(source.getSkuId());
        copy.setSkuCode(source.getSkuCode());
        copy.setPhysicalQty(source.getPhysicalQty());
        copy.setLockedQty(source.getLockedQty());
        copy.setAvailableQty(source.getAvailableQty());
        return copy;
    }
}
