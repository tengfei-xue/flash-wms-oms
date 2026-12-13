package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.core.security.OperatorSupport;
import com.flash.common.api.dto.inventory.ReserveLineItem;
import com.flash.common.api.dto.inventory.StockReleaseRequest;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.entity.WmsInventoryReserve;
import com.flash.wms.enums.ReserveStatus;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.mapper.InventoryReserveMapper;
import com.flash.wms.service.support.StockLockSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * 释放预占：锁定转可用（订单取消）。
 * 顺序与预占对称：先 Redis 回加，再 DB 解锁；DB 失败则补偿扣回 Redis。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockReleaseService {

    /** 乐观锁冲突时 DB 更新最大重试次数（P2-5） */
    private static final int VERSION_RETRY_MAX = 3;

    /** SKU 级锁等待/租约（与预占侧保持一致） */
    private static final long LOCK_WAIT_SECONDS = 10;
    private static final long LOCK_LEASE_SECONDS = 60;

    private final InventoryReserveMapper inventoryReserveMapper;
    private final InventoryMapper inventoryMapper;
    private final InventoryFlowService inventoryFlowService;
    private final RedisStockService redisStockService;
    private final StockLockSupport stockLockSupport;
    private final PlatformTransactionManager platformTransactionManager;

    /**
     * 释放预占库存。
     * Redis 不在 DB 事务回滚范围内：必须先 Redis 再 DB，失败靠 batchCompensateRelease 补偿。
     *
     * 锁策略与预占侧一致：按 SKU 维度加锁（升序加、逆序放），不同 SKU 可并行，
     * 避免原整仓锁造成的吞吐上限。
     */
    public int release(StockReleaseRequest request) {
        //首先根据订单号查询出所有锁定的库存
        List<WmsInventoryReserve> locked = listLocked(request.getOrderNo());
        if (locked.isEmpty()) {
            // 幂等：无 LOCKED。若仅有 DEDUCTED，说明已出库确认，取消不冲正（产品边界）
            Long deducted = inventoryReserveMapper.selectCount(
                    new LambdaQueryWrapper<WmsInventoryReserve>()
                            .eq(WmsInventoryReserve::getOrderNo, request.getOrderNo())
                            .eq(WmsInventoryReserve::getReserveStatus, ReserveStatus.DEDUCTED.name()));
            if (deducted != null && deducted > 0) {
                log.info("[释放幂等] 订单 {} 仅有 DEDUCTED 记录，出库已确认，取消不冲正", request.getOrderNo());
            }
            return 0;
        }
        //获取该订单中的所有SKU的仓库ID
        Long warehouseId = locked.get(0).getWarehouseId();
        List<String> skuCodes = locked.stream()
                .map(WmsInventoryReserve::getSkuCode)
                .distinct()
                .toList();

        return stockLockSupport.withSkuLocks(
                warehouseId, skuCodes,
                LOCK_WAIT_SECONDS, LOCK_LEASE_SECONDS, "库存释放",
                () -> {
                    List<WmsInventoryReserve> current = listLocked(request.getOrderNo());
                    if (current.isEmpty()) {
                        return 0;
                    }
                    for (WmsInventoryReserve row : current) {
                        if (!warehouseId.equals(row.getWarehouseId()) || !skuCodes.contains(row.getSkuCode())
                                || row.getReserveQty() == null || row.getReserveQty() <= 0) {
                            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "预占范围或数量异常");
                        }
                    }
                    return doRelease(warehouseId, request, current);
                });
    }

    /**
     * 在 SKU 锁保护下执行释放：先 Redis 回加，再 DB 解锁
     */
    private int doRelease(Long warehouseId, StockReleaseRequest request,
                           List<WmsInventoryReserve> locked) {
        //构建 Redis 操作的库存行项目列表
        List<ReserveLineItem> redisLines = buildRedisLines(locked);

        // Redis 在事务外执行；DB 用 TransactionTemplate，避免自调用导致 @Transactional 失效
        boolean redisDone = false;
        try {
            // 先执行 Redis 库存回加
            redisDone = redisStockService.batchIncrAvailable(warehouseId, request.getOrderNo(), redisLines);
            // Redis 已成功后，用编程式事务（TransactionTemplate）包住 DB 多行更新。
            // 不用本类方法上的 @Transactional：releaseDb 是 private 自调用，Spring AOP 代理进不来，注解会失效。
            TransactionTemplate tx = new TransactionTemplate(platformTransactionManager);
            return tx.execute(status -> releaseDb(request, locked));
        } catch (RuntimeException ex) {
            if (redisDone) {
                log.error("[释放补偿] Redis 已回加但 DB 失败，扣回 Redis 并清 release:done: orderNo={}",
                        request.getOrderNo(), ex);
                redisStockService.batchCompensateRelease(warehouseId, request.getOrderNo(), redisLines);
            }
            throw ex;
        }
    }

    /**
     * 事务内：LOCKED → 三账解锁 + 流水 UNLOCK + reserve=RELEASED
     */
    private int releaseDb(StockReleaseRequest request, List<WmsInventoryReserve> reserves) {
        int releasedQty = 0;
        String reason = request.getReason() != null ? request.getReason() : "订单取消释放";
        // 操作人：请求体 > SecurityContext > 0（系统）
        long operatorId = OperatorSupport.resolve(request.getOperatorId());
        for (WmsInventoryReserve reserve : reserves) {
            // 释放库存            
            unlockInventoryWithRetry(reserve, request.getOrderNo(), reason, operatorId);
            // 更新库存预占状态
            int changed = inventoryReserveMapper.update(null,
                    new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<WmsInventoryReserve>()
                            .eq(WmsInventoryReserve::getId, reserve.getId())
                            .eq(WmsInventoryReserve::getReserveStatus, ReserveStatus.LOCKED.name())
                            .set(WmsInventoryReserve::getReserveStatus, ReserveStatus.RELEASED.name()));
            if (changed != 1) {
                throw new BusinessException(ResultCode.DUPLICATE_REQUEST.getCode(), "预占状态发生变化");
            }
            releasedQty = Math.addExact(releasedQty, reserve.getReserveQty());
        }
        return releasedQty;
    }

    /**
     * 乐观锁更新库存；updated==0 时重查再试，最多 VERSION_RETRY_MAX 次
     */
    private void unlockInventoryWithRetry(WmsInventoryReserve reserve, String orderNo, String reason, long operatorId) {
        for (int attempt = 1; attempt <= VERSION_RETRY_MAX; attempt++) {
            WmsInventory inv = findInventory(reserve.getWarehouseId(), reserve.getSkuCode());
            if (inv.getLockedQty() == null || inv.getLockedQty() < reserve.getReserveQty()) {
                throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "库存锁定量小于待释放数量");
            }
            WmsInventory before = copy(inv);
            inv.setLockedQty(inv.getLockedQty() - reserve.getReserveQty());
            inv.setAvailableQty(Math.addExact(inv.getAvailableQty(), reserve.getReserveQty()));
            int updated = inventoryMapper.updateById(inv);
            // 库存释放成功后，记录库存流水
            if (updated > 0) {
                inventoryFlowService.record(before, inv, "UNLOCK", orderNo,
                        0, -reserve.getReserveQty(), reserve.getReserveQty(), reason, operatorId);
                return;
            }
            log.warn("[释放重试] 乐观锁冲突 attempt={}/{} sku={} orderNo={}",
                    attempt, VERSION_RETRY_MAX, reserve.getSkuCode(), orderNo);
        }
        throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), "库存更新失败，请重试");
    }

    /**
     * 根据订单号查询锁定的库存
     */
    private List<WmsInventoryReserve> listLocked(String orderNo) {
        return inventoryReserveMapper.selectList(
                new LambdaQueryWrapper<WmsInventoryReserve>()
                        .eq(WmsInventoryReserve::getOrderNo, orderNo)
                        .eq(WmsInventoryReserve::getReserveStatus, ReserveStatus.LOCKED.name()));
    }

    /**
     * 构建 Redis 操作的库存行项目列表
     */
    private List<ReserveLineItem> buildRedisLines(List<WmsInventoryReserve> reserves) {
        List<ReserveLineItem> redisLines = new ArrayList<>();
        for (WmsInventoryReserve reserve : reserves) {
            ReserveLineItem line = new ReserveLineItem();
            line.setSkuCode(reserve.getSkuCode());
            line.setQuantity(reserve.getReserveQty());
            line.setOrderItemId(reserve.getOrderItemId());
            redisLines.add(line);
        }
        return redisLines;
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
