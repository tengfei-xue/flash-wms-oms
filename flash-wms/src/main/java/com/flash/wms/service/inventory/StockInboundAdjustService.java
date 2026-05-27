package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.wms.dto.inventory.StockAdjustRequest;
import com.flash.wms.dto.inventory.StockInboundRequest;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.service.InventoryFlowService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 入库与盘点调整
 */
@Service
@RequiredArgsConstructor
public class StockInboundAdjustService {

    private final InventoryMapper inventoryMapper;
    private final InventoryFlowService inventoryFlowService;
    private final RedisStockService redisStockService;

    /**
     * 入库
     */
    @Transactional
    public WmsInventory inbound(StockInboundRequest request) {
        // 根据仓库ID和sku编码查询库存
        WmsInventory inv = findInventory(request.getWarehouseId(), request.getSkuCode());
        // 创建一个库存快照
        WmsInventory before = copy(inv);
        // 增加物理库存数量
        inv.setPhysicalQty(inv.getPhysicalQty() + request.getQuantity());
        // 增加可用库存数量
        inv.setAvailableQty(inv.getAvailableQty() + request.getQuantity());
        // 更新最后入库时间
        inv.setLastInboundTime(LocalDateTime.now());
        // 执行DB更新库存
        inventoryMapper.updateById(inv);
        // 执行DB库存流水记录
        inventoryFlowService.record(before, inv, "INBOUND", request.getBizNo(),
                request.getQuantity(), 0, request.getQuantity(),
                request.getRemark() != null ? request.getRemark() : "采购入库");
        // 同步新库存到Redis
        redisStockService.syncAvailableToRedis(inv.getWarehouseId(), inv.getSkuCode(), inv.getAvailableQty());
        return inv;
    }

    /**
     *  库存调整
     */
    @Transactional
    public WmsInventory adjust(StockAdjustRequest request) {
        //首先根据仓库ID和sku编码查询库存
        WmsInventory inv = findInventory(request.getWarehouseId(), request.getSkuCode());
        // 创建一个库存快照
        WmsInventory before = copy(inv);
        // 调整物理库存数量
        inv.setPhysicalQty(inv.getPhysicalQty() + request.getAdjustPhysical());
        // 调整锁定库存数量
        inv.setLockedQty(inv.getLockedQty() + request.getAdjustLocked());
        // 调整可用库存数量
        inv.setAvailableQty(inv.getAvailableQty() + request.getAdjustAvailable());
        if (inv.getPhysicalQty() != inv.getAvailableQty() + inv.getLockedQty()) {
            throw new BusinessException(ResultCode.INVENTORY_BALANCE_ERROR);
        }
        if (inv.getPhysicalQty() < 0 || inv.getAvailableQty() < 0 || inv.getLockedQty() < 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "调整后库存不能为负");
        }
        // 执行DB更新库存
        inventoryMapper.updateById(inv);
        // 执行DB库存流水记录
        inventoryFlowService.record(before, inv, "ADJUST", request.getBizNo(),
                request.getAdjustPhysical(), request.getAdjustLocked(), request.getAdjustAvailable(),
                request.getReason());
        // 同步新库存到Redis
        redisStockService.syncAvailableToRedis(inv.getWarehouseId(), inv.getSkuCode(), inv.getAvailableQty());
        return inv;
    }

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
