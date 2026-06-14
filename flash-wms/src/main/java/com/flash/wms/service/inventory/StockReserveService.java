package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.api.dto.inventory.StockReserveRequest;
import com.flash.common.api.dto.inventory.StockReserveResponse;
import com.flash.common.api.dto.inventory.ReserveLineItem;
import com.flash.common.api.dto.inventory.StockReserveBatchRequest;
import com.flash.common.api.dto.inventory.StockReserveBatchResponse;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.entity.WmsInventoryReserve;
import com.flash.wms.enums.ReserveStatus;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.mapper.InventoryReserveMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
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
     * 批量原子预占库存：orderNo 幂等（已存在 LOCKED 则直接返回成功结果，配合 OMS 孤儿预占/对账重试）
     */
    @Transactional
    public StockReserveBatchResponse batchReserve(StockReserveBatchRequest request) {
        // 按 SKU 编码升序加锁，保证并发线程对 wms_inventory 行锁顺序一致，避免死锁
        request.getLines().sort(Comparator.comparing(ReserveLineItem::getSkuCode));
        List<WmsInventoryReserve> existingReserves = inventoryReserveMapper.selectList(
                new LambdaQueryWrapper<WmsInventoryReserve>()
                        .eq(WmsInventoryReserve::getOrderNo, request.getOrderNo())
                        .eq(WmsInventoryReserve::getReserveStatus, ReserveStatus.LOCKED.name()));
        if (!existingReserves.isEmpty()) {
            log.info("[预占幂等] 订单号 {} 已存在 LOCKED 预占记录，直接返回", request.getOrderNo());
            return buildIdempotentResponse(request.getOrderNo(), request.getWarehouseId(), existingReserves);
        }
        List<WmsInventory> inventories = new ArrayList<>();
        for (ReserveLineItem line : request.getLines()) {
            WmsInventory inv = findInventory(request.getWarehouseId(), line.getSkuCode());
            if (inv.getAvailableQty() < line.getQuantity()) {
                throw new BusinessException(ResultCode.STOCK_NOT_ENOUGH.getCode(),
                        "SKU " + line.getSkuCode() + " 可用库存不足");
            }
            inventories.add(inv);
        }
        boolean redisDone = false;
        try {
            // 扣减 Redis 可用库存
            redisStockService.batchDeductAvailable(request.getWarehouseId(), request.getOrderNo(), request.getLines());
            redisDone = true;
            List<StockReserveBatchResponse.LineResult> lineResults = new ArrayList<>();
            for (int i = 0; i < request.getLines().size(); i++) {
                ReserveLineItem line = request.getLines().get(i);
                WmsInventory before = copy(inventories.get(i));
                WmsInventory inv = inventories.get(i);
                inv.setAvailableQty(inv.getAvailableQty() - line.getQuantity());
                inv.setLockedQty(inv.getLockedQty() + line.getQuantity());
                int updated = inventoryMapper.updateById(inv);
                if (updated == 0) {
                    throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), "库存更新失败，请重试");
                }
                inventoryFlowService.record(before, inv, "LOCK", request.getOrderNo(),
                        0, line.getQuantity(), -line.getQuantity(), "订单批量预占");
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
                redisStockService.batchCompensateReserve(request.getWarehouseId(), request.getOrderNo(), request.getLines());
            }
            throw ex;
        }
    }

    /**
     * 根据已有 LOCKED 预占记录组装幂等成功响应
     */
    private StockReserveBatchResponse buildIdempotentResponse(String orderNo, Long warehouseId,
                                                              List<WmsInventoryReserve> reserves) {
        List<StockReserveBatchResponse.LineResult> lineResults = new ArrayList<>();
        for (WmsInventoryReserve reserve : reserves) {
            WmsInventory inv = findInventory(reserve.getWarehouseId(), reserve.getSkuCode());
            lineResults.add(new StockReserveBatchResponse.LineResult(reserve.getSkuCode(), inv.getAvailableQty()));
        }
        return new StockReserveBatchResponse(orderNo, warehouseId, lineResults);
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
