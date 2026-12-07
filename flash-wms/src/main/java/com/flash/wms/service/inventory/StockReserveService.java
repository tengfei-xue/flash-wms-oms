package com.flash.wms.service.inventory;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.common.core.security.OperatorSupport;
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
import com.flash.wms.service.support.StockLockSupport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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

    /** 同 SKU 串行后冲突应极少；仍保留少量重试应对入库等旁路写 */
    private static final int MAX_OPTIMISTIC_RETRY = 8;

    /** 整段预占可能含 DB，等待/租约略长于纯 Lua */
    private static final long LOCK_WAIT_SECONDS = 10;
    private static final long LOCK_LEASE_SECONDS = 60;

    private final InventoryMapper inventoryMapper;
    private final InventoryReserveMapper inventoryReserveMapper;
    private final InventoryFlowService inventoryFlowService;
    private final RedisStockService redisStockService;
    private final StockLockSupport stockLockSupport;
    private final PlatformTransactionManager transactionManager;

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
        // 必须用可变 List：batchReserve 内会对 lines 原地 sort
        batch.setLines(new ArrayList<>(List.of(line)));
        StockReserveBatchResponse batchResult = batchReserve(batch);
        StockReserveBatchResponse.LineResult first = batchResult.getLines().get(0);
        return new StockReserveResponse(
                batchResult.getWarehouseId(),
                first.getSkuCode(),
                first.getRemainingAvailable());
    }

    /**
     * 批量原子预占库存。
     *
     * 性能优化（针对实测「吞吐恒定 96 QPS、加并发只增延迟」的整仓串行化瓶颈）：
     * 1) 锁粒度由「整仓一把锁」下沉为「SKU 维度多把锁」，不同 SKU 可并行；
     * 2) 多 SKU 按 skuCode 升序加锁、逆序释放，保证全局加锁顺序一致，避免死锁。
     *
     * 注：曾尝试将 DB 落账移出锁外（锁内只做 Redis 扣减），实测在 1000 并发同 SKU
     * 场景下大量请求同时争抢 wms_inventory 单行乐观锁，8 次重试上限被打满，
     * 500 比例高达 75%，属于负向优化，已回退。DB 落账仍保持锁内执行，
     * 由锁天然串行化行级竞争。
     */
    public StockReserveBatchResponse batchReserve(StockReserveBatchRequest request) {
        // 按 SKU 编码升序加锁，保证并发线程对 wms_inventory 行锁顺序一致，避免死锁
        // 拷贝为可变列表，避免调用方传入 List.of(...) 等不可变集合时 sort 抛 UnsupportedOperationException
        List<ReserveLineItem> lines = new ArrayList<>(request.getLines());
        lines.sort(Comparator.comparing(ReserveLineItem::getSkuCode));
        request.setLines(lines);

        // 快路径：锁外幂等（无写）
        StockReserveBatchResponse idempotent = tryIdempotentHit(request);
        if (idempotent != null) {
            return idempotent;
        }

        List<String> skuCodes = lines.stream()
                .map(ReserveLineItem::getSkuCode)
                .distinct()
                .toList();

        return stockLockSupport.withSkuLocks(
                request.getWarehouseId(), skuCodes,
                LOCK_WAIT_SECONDS, LOCK_LEASE_SECONDS, "批量预占",
                () -> {
                    // 锁内开事务：先提交再解锁，避免他线程读到未提交版本；
                    // 同时让 DB 行级竞争被 SKU 锁串行化，避免乐观锁重试被打满
                    TransactionTemplate tx = new TransactionTemplate(transactionManager);
                    return tx.execute(status -> reserveUnderSkuLocks(request));
                });
    }

    /**
     * 已持有 SKU 锁：Redis 扣减 + DB 落账
     */
    private StockReserveBatchResponse reserveUnderSkuLocks(StockReserveBatchRequest request) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        return tx.execute(status -> {
            // 事务内二次幂等确认：并发下另一线程可能已完成 DB 落账
            StockReserveBatchResponse idempotent = tryIdempotentHit(request);
            if (idempotent != null) {
                return idempotent;
            }

            // DB 侧预检：快速失败，避免 Redis 扣了才发现库存不足
            for (ReserveLineItem line : request.getLines()) {
                WmsInventory pre = findInventory(request.getWarehouseId(), line.getSkuCode());
                if (pre.getAvailableQty() < line.getQuantity()) {
                    throw new BusinessException(ResultCode.STOCK_NOT_ENOUGH.getCode(),
                            "SKU " + line.getSkuCode() + " 可用库存不足");
                }
            }

            boolean redisDone = false;
            try {
                // Redis Lua 原子扣减（orderNo 级幂等，微秒级）
                redisStockService.batchDeductAvailable(
                        request.getWarehouseId(), request.getOrderNo(), request.getLines());
                redisDone = true;

                List<StockReserveBatchResponse.LineResult> lineResults = new ArrayList<>();
                for (ReserveLineItem line : request.getLines()) {
                    WmsInventory inv = null;
                    WmsInventory before = null;
                    int updated = 0;
                    // @Version 冲突时重新 select 再算，最多重试 MAX_OPTIMISTIC_RETRY 次
                    for (int attempt = 1; attempt <= MAX_OPTIMISTIC_RETRY; attempt++) {
                        inv = findInventory(request.getWarehouseId(), line.getSkuCode());
                        if (inv.getAvailableQty() < line.getQuantity()) {
                            throw new BusinessException(ResultCode.STOCK_NOT_ENOUGH.getCode(),
                                    "SKU " + line.getSkuCode() + " 可用库存不足");
                        }
                        before = copy(inv);
                        inv.setAvailableQty(inv.getAvailableQty() - line.getQuantity());
                        inv.setLockedQty(inv.getLockedQty() + line.getQuantity());
                        updated = inventoryMapper.updateById(inv);
                        if (updated > 0) {
                            break;
                        }
                        log.warn("[预占乐观锁] SKU {} 更新冲突，第 {} 次重试", line.getSkuCode(), attempt);
                    }
                    if (updated == 0) {
                        throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), "库存更新失败，请重试");
                    }
                    // 数据库库存更新成功，记录库存流水（操作人：请求体 > SecurityContext > 0）
                    inventoryFlowService.record(before, inv, "LOCK", request.getOrderNo(),
                            0, line.getQuantity(), -line.getQuantity(), "订单批量预占",
                            OperatorSupport.resolve(request.getOperatorId()));
                    // 库存流水记录成功后，记录库存预占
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
                    redisStockService.batchCompensateReserve(
                            request.getWarehouseId(), request.getOrderNo(), request.getLines());
                }
                throw ex;
            }
        });
    }

    private StockReserveBatchResponse tryIdempotentHit(StockReserveBatchRequest request) {
        List<WmsInventoryReserve> existingReserves = inventoryReserveMapper.selectList(
                new LambdaQueryWrapper<WmsInventoryReserve>()
                        .eq(WmsInventoryReserve::getOrderNo, request.getOrderNo())
                        .eq(WmsInventoryReserve::getReserveStatus, ReserveStatus.LOCKED.name()));
        if (existingReserves.isEmpty()) {
            return null;
        }
        assertReserveLinesMatch(existingReserves, request.getLines());
        log.info("[预占幂等] 订单号 {} 已存在 LOCKED 预占记录，直接返回", request.getOrderNo());
        return buildIdempotentResponse(request.getOrderNo(), request.getWarehouseId(), existingReserves);
    }

    private void assertReserveLinesMatch(List<WmsInventoryReserve> existing, List<ReserveLineItem> requestLines) {
        // 首先将现有预占记录按 skuCode 升序排序
        List<WmsInventoryReserve> sortedExisting = new ArrayList<>(existing);
        sortedExisting.sort(Comparator.comparing(WmsInventoryReserve::getSkuCode));
        if (sortedExisting.size() != requestLines.size()) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                    "预占幂等行不一致：已有 LOCKED 行数与请求不符");
        }
        for (int i = 0; i < sortedExisting.size(); i++) {
            WmsInventoryReserve reserve = sortedExisting.get(i);
            ReserveLineItem line = requestLines.get(i);
            if (!reserve.getSkuCode().equals(line.getSkuCode())
                    || !reserve.getReserveQty().equals(line.getQuantity())) {
                throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                        "预占幂等行不一致：SKU/数量与已有 LOCKED 记录不符");
            }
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
