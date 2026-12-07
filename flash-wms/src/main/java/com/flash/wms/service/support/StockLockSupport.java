package com.flash.wms.service.support;

import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 库存锁支持：锁粒度下沉到 SKU 维度。
 *
 * 背景：原实现使用 {@code flash:lock:stock:batch:{warehouseId}} 整仓一把锁，
 * 导致同仓所有 SKU 的预占/释放完全串行化，实测吞吐恒定在 96 QPS 且不随并发扩展，
 * 同 SKU 与异 SKU 对照实验吞吐比 1.00x，确认瓶颈为锁粒度而非 SKU 热点竞争。
 *
 * 现改为 {@code flash:lock:stock:{warehouseId}:{skuCode}} 按 SKU 加锁：
 * - 不同 SKU 可并行，吞吐随 SKU 数量提升；
 * - 同 SKU 仍严格串行，正确性语义不变；
 * - 多 SKU 批次按 skuCode 升序加锁、逆序释放，避免死锁。
 *
 * Redis Lua 本身原子，此处加锁用于隔离「脚本执行」与「补偿回滚」的交错，
 * 保留该语义是有必要的。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StockLockSupport {

    /** SKU 级锁前缀；与历史键名 flash:lock:stock:batch:* 不冲突，便于灰度共存 */
    private static final String SKU_LOCK_PREFIX = "flash:lock:stock:";

    private final RedissonClient redissonClient;

    /**
     * 构建 SKU 级锁键
     */
    public String skuLockKey(Long warehouseId, String skuCode) {
        return SKU_LOCK_PREFIX + warehouseId + ":" + skuCode;
    }

    /**
     * 在指定 SKU 集合的锁保护下执行 body。
     *
     * @param warehouseId  仓库ID
     * @param skuCodes     涉及的 SKU（内部去重并按字典序排序，保证加锁顺序一致）
     * @param waitSeconds  单把锁最长等待秒数
     * @param leaseSeconds 租约秒数，超时自动释放避免死锁
     * @param action       动作名，用于异常提示
     * @param body         锁内执行体
     */
    public <T> T withSkuLocks(Long warehouseId,
                              List<String> skuCodes,
                              long waitSeconds,
                              long leaseSeconds,
                              String action,
                              Supplier<T> body) {
        // 去重 + 排序：全局一致的加锁顺序是避免死锁的关键
        List<String> ordered = new ArrayList<>(new LinkedHashSet<>(skuCodes));
        ordered.sort(String::compareTo);

        List<RLock> acquired = new ArrayList<>(ordered.size());
        try {
            for (String skuCode : ordered) {
                RLock lock = redissonClient.getLock(skuLockKey(warehouseId, skuCode));
                if (!lock.tryLock(waitSeconds, leaseSeconds, TimeUnit.SECONDS)) {
                    throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(),
                            action + "繁忙（SKU " + skuCode + "），请稍后重试");
                }
                acquired.add(lock);
            }
            return body.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), action + "被中断");
        } finally {
            // 逆序释放
            for (int i = acquired.size() - 1; i >= 0; i--) {
                RLock lock = acquired.get(i);
                try {
                    if (lock.isHeldByCurrentThread()) {
                        lock.unlock();
                    }
                } catch (IllegalMonitorStateException ex) {
                    // 租约到期自动释放等边界，记录不抛出，避免影响主流程
                    log.warn("[库存锁] 释放异常（可能租约已过期）key={}", lock.getName());
                }
            }
        }
    }
}
