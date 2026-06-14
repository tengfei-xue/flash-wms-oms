package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.api.dto.inventory.ReserveLineItem;
import com.flash.common.api.dto.inventory.StockReleaseRequest;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.entity.WmsInventoryReserve;
import com.flash.wms.enums.ReserveStatus;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.mapper.InventoryReserveMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 释放预占：锁定转可用（订单取消）
 */
@Service
@RequiredArgsConstructor
public class StockReleaseService {

    private final InventoryReserveMapper inventoryReserveMapper;
    private final InventoryMapper inventoryMapper;
    private final InventoryFlowService inventoryFlowService;
    private final RedisStockService redisStockService;

    /**
     * 释放预占库存
     */
    @Transactional
    public void release(StockReleaseRequest request) {
        // 查询锁定的预占库存
        List<WmsInventoryReserve> reserves = inventoryReserveMapper.selectList(
                new LambdaQueryWrapper<WmsInventoryReserve>()
                        .eq(WmsInventoryReserve::getOrderNo, request.getOrderNo())
                        .eq(WmsInventoryReserve::getReserveStatus, ReserveStatus.LOCKED.name()));
        if (reserves.isEmpty()) {
            // 幂等：无 LOCKED 视为已释放
            return;
        }
        // 准备一个预占订单详情列表
        List<ReserveLineItem> redisLines = new ArrayList<>();
        // 由于一个预占订单中所有SKU的仓库ID都相同，所以这里取第一个即可
        Long warehouseId = reserves.get(0).getWarehouseId();
        // 遍历所有锁定的预占库存
        for (WmsInventoryReserve reserve : reserves) {
            // 根据仓库ID和SKU代码查询库存
            WmsInventory inv = findInventory(reserve.getWarehouseId(), reserve.getSkuCode());
            // 创建一个库存快照
            WmsInventory before = copy(inv);
            // 减少锁定数量
            inv.setLockedQty(inv.getLockedQty() - reserve.getReserveQty());
            // 增加可用数量
            inv.setAvailableQty(inv.getAvailableQty() + reserve.getReserveQty());
            // 执行DB更新库存
            inventoryMapper.updateById(inv);
            // 执行DB记录库存流水变更日志
            inventoryFlowService.record(before, inv, "UNLOCK", request.getOrderNo(),
                    0, -reserve.getReserveQty(), reserve.getReserveQty(),
                    request.getReason() != null ? request.getReason() : "订单取消释放");
            // 更新预占状态
            reserve.setReserveStatus(ReserveStatus.RELEASED.name());
            // 执行DB更新预占库存
            inventoryReserveMapper.updateById(reserve);

            ReserveLineItem line = new ReserveLineItem();
            line.setSkuCode(reserve.getSkuCode());
            line.setQuantity(reserve.getReserveQty());
            redisLines.add(line);
        }
        // 执行Redis批量增加可用数量（orderNo 幂等，配合 OMS WmsReleaseRetryHelper 重试）
        redisStockService.batchIncrAvailable(warehouseId, request.getOrderNo(), redisLines);
    }

    /**
     * 根据仓库ID和SKU代码查询库存
     */
    private WmsInventory findInventory(Long warehouseId, String skuCode) {
        WmsInventory inventory = inventoryMapper.selectOne(
                new LambdaQueryWrapper<WmsInventory>()
                        .eq(WmsInventory::getWarehouseId, warehouseId)
                        .eq(WmsInventory::getSkuCode, skuCode));
        if (inventory == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "库存不存在");
        }
        return inventory;
    }

    private WmsInventory copy(WmsInventory source) {
        WmsInventory copy = new WmsInventory();
        copy.setWarehouseId(source.getWarehouseId());
        copy.setSkuId(source.getSkuId());
        copy.setSkuCode(source.getSkuCode());
        copy.setPhysicalQty(source.getPhysicalQty());
        copy.setLockedQty(source.getLockedQty());
        copy.setAvailableQty(source.getAvailableQty());
        return copy;
    }
}
