package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.core.security.OperatorSupport;
import com.flash.common.api.dto.inventory.StockConfirmRequest;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.entity.WmsInventoryReserve;
import com.flash.wms.enums.ReserveStatus;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.mapper.InventoryReserveMapper;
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

    /** @Version 冲突时最多重试次数 */
    private static final int MAX_OPTIMISTIC_RETRY = 3;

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
            // 首先在携带乐观锁，扣减locked/physical库存
            deductLockedWithRetry(reserve, request);
            // 更新预占记录状态为实扣（DEDUCTED）
            reserve.setReserveStatus(ReserveStatus.DEDUCTED.name());
            // 执行DB更新预占记录
            inventoryReserveMapper.updateById(reserve);
        }
    }

    /**
     * 乐观锁扣减 locked/physical；冲突则重查重试
     */
    private void deductLockedWithRetry(WmsInventoryReserve reserve, StockConfirmRequest request) {
        int qty = reserve.getReserveQty();
        String remark = request.getRemark() != null ? request.getRemark() : "DELIVERING 配送出库";
        for (int attempt = 1; attempt <= MAX_OPTIMISTIC_RETRY; attempt++) {
            WmsInventory inv = inventoryMapper.selectOne(
                    new LambdaQueryWrapper<WmsInventory>()
                            .eq(WmsInventory::getWarehouseId, reserve.getWarehouseId())
                            .eq(WmsInventory::getSkuCode, reserve.getSkuCode()));
            if (inv == null) {
                throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "库存不存在");
            }
            WmsInventory before = copy(inv);
            inv.setLockedQty(inv.getLockedQty() - qty);
            inv.setPhysicalQty(inv.getPhysicalQty() - qty);
            inv.setLastOutboundTime(LocalDateTime.now());
            if (inventoryMapper.updateById(inv) > 0) {
                // 库存扣减成功后，记录库存流水
                inventoryFlowService.record(before, inv, "OUTBOUND", request.getOrderNo(),
                        -qty, -qty, 0, remark, OperatorSupport.resolve(request.getOperatorId()));
                // 库存流水记录成功后，返回
                return;
            }
            // 如果乐观锁冲突，进入下一轮重试
        }
        // 如果所有重试都失败，则抛出异常
        throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), "库存更新失败，请重试");
    }
    /**
     * 复制库存对象
     */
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
