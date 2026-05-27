package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.wms.dto.inventory.StockConfirmRequest;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.entity.WmsInventoryReserve;
import com.flash.wms.enums.ReserveStatus;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.mapper.InventoryReserveMapper;
import com.flash.wms.service.InventoryFlowService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * DELIVERING 出库确认：锁定转实扣，physical 减少（Redis 在预占时已扣 available，此处不再动 Redis）
 */
@Service
@RequiredArgsConstructor
public class StockConfirmService {

    private final InventoryReserveMapper inventoryReserveMapper;
    private final InventoryMapper inventoryMapper;
    private final InventoryFlowService inventoryFlowService;

    /**
     * 出库确认：预占订单状态从锁定（LOCKED）转实扣（DEDUCTED），physical库存减少（Redis 在预占时已扣 available，此处不再动 Redis）
     */
    @Transactional
    public void confirm(StockConfirmRequest request) {
        // 首先根据订单号查询预占记录，状态为锁定（LOCKED）
        List<WmsInventoryReserve> locked = inventoryReserveMapper.selectList(
                new LambdaQueryWrapper<WmsInventoryReserve>()
                        .eq(WmsInventoryReserve::getOrderNo, request.getOrderNo())
                        .eq(WmsInventoryReserve::getReserveStatus, ReserveStatus.LOCKED.name()));
        if (locked.isEmpty()) {
            // 如果没有锁定的预占记录，则查询是否已经存在实扣的预占记录
            Long deducted = inventoryReserveMapper.selectCount(
                    new LambdaQueryWrapper<WmsInventoryReserve>()
                            .eq(WmsInventoryReserve::getOrderNo, request.getOrderNo())
                            .eq(WmsInventoryReserve::getReserveStatus, ReserveStatus.DEDUCTED.name()));
            // 如果存在实扣的预占记录，则直接返回
            if (deducted > 0) {
                return;
            }
            // 如果不存在实扣的预占记录，则抛出异常，表示预占记录不存在
            throw new BusinessException(ResultCode.RESERVE_NOT_FOUND);
        }
        // 遍历锁定的预占记录
        for (WmsInventoryReserve reserve : locked) {
            // 如果仓库ID与预占记录不一致，则抛出异常
            if (!reserve.getWarehouseId().equals(request.getWarehouseId())) {
                throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "仓库与预占记录不一致");
            }
            // 根据仓库ID和SKU编号查询库存记录
            WmsInventory inv = inventoryMapper.selectOne(
                    new LambdaQueryWrapper<WmsInventory>()
                            .eq(WmsInventory::getWarehouseId, reserve.getWarehouseId())
                            .eq(WmsInventory::getSkuCode, reserve.getSkuCode()));
            // 首先复制一份库存记录，用于记录库存变化前的状态
            WmsInventory before = copy(inv);

            int qty = reserve.getReserveQty();
            // 减少锁定数量
            inv.setLockedQty(inv.getLockedQty() - qty);
            // 减少物理库存数量
            inv.setPhysicalQty(inv.getPhysicalQty() - qty);
            // 更新最后出库时间
            inv.setLastOutboundTime(LocalDateTime.now());
            // 执行DB更新库存记录
            inventoryMapper.updateById(inv);
            // 执行DB库存流水记录
            String remark = request.getRemark() != null ? request.getRemark() : "DELIVERING 配送出库";
            inventoryFlowService.record(before, inv, "OUTBOUND", request.getOrderNo(),
                    -qty, -qty, 0, remark);

            // 更新预占记录状态为实扣（DEDUCTED）
            reserve.setReserveStatus(ReserveStatus.DEDUCTED.name());
            // 执行DB更新预占记录
            inventoryReserveMapper.updateById(reserve);
        }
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
