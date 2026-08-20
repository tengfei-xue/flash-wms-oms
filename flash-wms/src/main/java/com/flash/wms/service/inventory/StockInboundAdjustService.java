package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.core.security.OperatorSupport;
import com.flash.common.api.dto.inventory.StockAdjustRequest;
import com.flash.common.api.dto.inventory.StockInboundRequest;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.entity.WmsInventoryFlow;
import com.flash.wms.mapper.InventoryFlowMapper;
import com.flash.wms.mapper.InventoryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 入库与盘点调整
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockInboundAdjustService {

    /** @Version 冲突时最多重试次数 */
    private static final int MAX_OPTIMISTIC_RETRY = 3;

    private final InventoryMapper inventoryMapper;
    private final InventoryFlowMapper inventoryFlowMapper;
    private final InventoryFlowService inventoryFlowService;
    private final RedisStockService redisStockService;

    /**
     * 入库。
     * 幂等口径：同一 bizType=INBOUND + bizNo 若流水已存在，直接返回当前库存，不重复改账、不加 Redis。
     */
    @Transactional
    public WmsInventory inbound(StockInboundRequest request) {
        // 幂等：同 bizNo 的 INBOUND 流水已存在则视为已处理
        if (flowExists("INBOUND", request.getBizNo())) {
            log.info("[入库幂等] bizNo={} 流水已存在，直接返回当前库存", request.getBizNo());
            return findInventory(request.getWarehouseId(), request.getSkuCode());
        }
        WmsInventory inv = null;
        WmsInventory before = null;
        for (int attempt = 1; attempt <= MAX_OPTIMISTIC_RETRY; attempt++) {
            inv = findInventory(request.getWarehouseId(), request.getSkuCode());
            before = copy(inv);
            inv.setPhysicalQty(inv.getPhysicalQty() + request.getQuantity());
            inv.setAvailableQty(inv.getAvailableQty() + request.getQuantity());
            inv.setLastInboundTime(LocalDateTime.now());
            if (inventoryMapper.updateById(inv) > 0) {
                break;
            }
            if (attempt == MAX_OPTIMISTIC_RETRY) {
                throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), "库存更新失败，请重试");
            }
            log.warn("[入库乐观锁] SKU {} 更新冲突，第 {} 次重试", request.getSkuCode(), attempt);
            inv = null;
        }
        inventoryFlowService.record(before, inv, "INBOUND", request.getBizNo(),
                request.getQuantity(), 0, request.getQuantity(),
                request.getRemark() != null ? request.getRemark() : "采购入库",
                OperatorSupport.resolve(request.getOperatorId()));
        // 同步库存到Redis
        redisStockService.syncAvailableToRedis(inv.getWarehouseId(), inv.getSkuCode(), inv.getAvailableQty());
        return inv;
    }

    /**
     * 库存调整。
     * 幂等口径：同一 bizType=ADJUST + bizNo 若流水已存在，直接返回当前库存，不重复改账。
     */
    @Transactional
    public WmsInventory adjust(StockAdjustRequest request) {
        // 幂等：同 bizNo 的 ADJUST 流水已存在则视为已处理
        if (flowExists("ADJUST", request.getBizNo())) {
            log.info("[调整幂等] bizNo={} 流水已存在，直接返回当前库存", request.getBizNo());
            return findInventory(request.getWarehouseId(), request.getSkuCode());
        }
        WmsInventory inv = null;
        WmsInventory before = null;
        for (int attempt = 1; attempt <= MAX_OPTIMISTIC_RETRY; attempt++) {
            inv = findInventory(request.getWarehouseId(), request.getSkuCode());
            before = copy(inv);
            inv.setPhysicalQty(inv.getPhysicalQty() + request.getAdjustPhysical());
            inv.setLockedQty(inv.getLockedQty() + request.getAdjustLocked());
            inv.setAvailableQty(inv.getAvailableQty() + request.getAdjustAvailable());
            if (inv.getPhysicalQty() != inv.getAvailableQty() + inv.getLockedQty()) {
                throw new BusinessException(ResultCode.INVENTORY_BALANCE_ERROR);
            }
            if (inv.getPhysicalQty() < 0 || inv.getAvailableQty() < 0 || inv.getLockedQty() < 0) {
                throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "调整后库存不能为负");
            }
            if (inventoryMapper.updateById(inv) > 0) {
                break;
            }
            if (attempt == MAX_OPTIMISTIC_RETRY) {
                throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), "库存更新失败，请重试");
            }
            log.warn("[调整乐观锁] SKU {} 更新冲突，第 {} 次重试", request.getSkuCode(), attempt);
            inv = null;
        }
        inventoryFlowService.record(before, inv, "ADJUST", request.getBizNo(),
                request.getAdjustPhysical(), request.getAdjustLocked(), request.getAdjustAvailable(),
                request.getReason(),
                OperatorSupport.resolve(request.getOperatorId()));
        redisStockService.syncAvailableToRedis(inv.getWarehouseId(), inv.getSkuCode(), inv.getAvailableQty());
        return inv;
    }

    /**
     * 是否已存在指定业务类型 + 业务单号的流水（入库/调整幂等判定）
     */
    private boolean flowExists(String bizType, String bizNo) {
        Long count = inventoryFlowMapper.selectCount(
                new LambdaQueryWrapper<WmsInventoryFlow>()
                        .eq(WmsInventoryFlow::getBizType, bizType)
                        .eq(WmsInventoryFlow::getBizNo, bizNo));
        return count != null && count > 0;
    }

    /**
     * 根据仓库和SKU码查询库存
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
