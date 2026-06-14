package com.flash.wms.service.inventory;

import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.api.dto.inventory.ReserveLineItem;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.mapper.InventoryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Redis 库存操作：Key 存可用库存，批量 Lua 保证原子预占/回滚，orderNo 单据级幂等
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RedisStockService {

    private static final String STOCK_KEY_PREFIX = "flash:stock:";
    /** 预占完成幂等标记：同一 orderNo 重复预占不再扣减 */
    private static final String RESERVE_DONE_PREFIX = "flash:stock:reserve:done:";
    /** 释放完成幂等标记：同一 orderNo 重复释放不再回加 */
    private static final String RELEASE_DONE_PREFIX = "flash:stock:release:done:";

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisScript<Long> stockReserveBatchScript;
    private final RedisScript<Long> stockReleaseBatchScript;
    private final RedisScript<Long> stockCompensateBatchScript;
    private final RedissonClient redissonClient;
    private final InventoryMapper inventoryMapper;

    /**
     * 构建库存 Key
     */
    public String buildStockKey(Long warehouseId, String skuCode) {
        return STOCK_KEY_PREFIX + warehouseId + ":" + skuCode;
    }

    /**
     * 批量扣减可用库存，任一 SKU 不足则全部不扣；同一 orderNo 幂等重入直接成功
     */
    public void batchDeductAvailable(Long warehouseId, String orderNo, List<ReserveLineItem> lines) {
        if (lines.isEmpty()) {
            return;
        }
        requireOrderNo(orderNo);
        List<String> keys = buildScriptKeys(RESERVE_DONE_PREFIX + orderNo, warehouseId, lines);
        List<String> args = buildQuantityArgs(lines);
        executeBatchScript(warehouseId, stockReserveBatchScript, keys, args, "批量预占", true);
    }

    /**
     * 批量回加可用库存（订单取消释放），同一 orderNo 幂等重入直接成功
     */
    public void batchIncrAvailable(Long warehouseId, String orderNo, List<ReserveLineItem> lines) {
        if (lines.isEmpty()) {
            return;
        }
        requireOrderNo(orderNo);
        List<String> keys = buildScriptKeys(RELEASE_DONE_PREFIX + orderNo, warehouseId, lines);
        List<String> args = buildQuantityArgs(lines);
        executeBatchScript(warehouseId, stockReleaseBatchScript, keys, args, "批量释放", false);
    }

    /**
     * 预占 DB 失败补偿：回加 Redis 并清除预占幂等标记，允许 OMS 超时重试再次预占
     */
    public void batchCompensateReserve(Long warehouseId, String orderNo, List<ReserveLineItem> lines) {
        if (lines.isEmpty()) {
            return;
        }
        requireOrderNo(orderNo);
        List<String> keys = buildScriptKeys(RESERVE_DONE_PREFIX + orderNo, warehouseId, lines);
        List<String> args = buildQuantityArgs(lines);
        executeBatchScript(warehouseId, stockCompensateBatchScript, keys, args, "预占补偿", false);
    }

    /**
     * 将单个 SKU 的可用库存同步写入 Redis
     */
    public void syncAvailableToRedis(Long warehouseId, String skuCode, int availableQty) {
        stringRedisTemplate.opsForValue().set(buildStockKey(warehouseId, skuCode), String.valueOf(availableQty));
    }

    public int getRedisAvailable(Long warehouseId, String skuCode) {
        String value = stringRedisTemplate.opsForValue().get(buildStockKey(warehouseId, skuCode));
        return value == null ? 0 : Integer.parseInt(value);
    }

    /** 全量将 DB 可用库存写入 Redis */
    public int syncAllFromDb() {
        List<WmsInventory> list = inventoryMapper.selectList(new LambdaQueryWrapper<>());
        for (WmsInventory inv : list) {
            syncAvailableToRedis(inv.getWarehouseId(), inv.getSkuCode(), inv.getAvailableQty());
        }
        return list.size();
    }

    public void syncOneFromDb(Long warehouseId, String skuCode) {
        WmsInventory inv = inventoryMapper.selectOne(
                new LambdaQueryWrapper<WmsInventory>()
                        .eq(WmsInventory::getWarehouseId, warehouseId)
                        .eq(WmsInventory::getSkuCode, skuCode));
        if (inv == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "库存不存在");
        }
        syncAvailableToRedis(warehouseId, skuCode, inv.getAvailableQty());
    }

    /**
     * 构建 Lua 脚本的 Key 列表
     */
    private List<String> buildScriptKeys(String idempotentKey, Long warehouseId, List<ReserveLineItem> lines) {
        List<String> keys = new ArrayList<>();
        keys.add(idempotentKey);
        for (ReserveLineItem line : lines) {
            keys.add(buildStockKey(warehouseId, line.getSkuCode()));
        }
        return keys;
    }

    /**
     * 构建 Lua 脚本的参数列表
     */
    private List<String> buildQuantityArgs(List<ReserveLineItem> lines) {
        List<String> args = new ArrayList<>();
        for (ReserveLineItem line : lines) {
            args.add(String.valueOf(line.getQuantity()));
        }
        return args;
    }

    private void requireOrderNo(String orderNo) {
        if (!StringUtils.hasText(orderNo)) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "orderNo 不能为空");
        }
    }

    /**
     * 执行批量库存 Lua 脚本；返回值 0/1 均视为成功（1 表示幂等重入）
     */
    private void executeBatchScript(Long warehouseId, RedisScript<Long> script,
                                    List<String> keys, List<String> args, String action,
                                    boolean reserveScript) {
        String lockKey = "flash:lock:stock:batch:" + warehouseId;
        RLock lock = redissonClient.getLock(lockKey);
        try {
            if (!lock.tryLock(3, 15, TimeUnit.SECONDS)) {
                throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), action + "繁忙，请稍后重试");
            }
            Long result = stringRedisTemplate.execute(script, keys, args.toArray());
            if (result == null) {
                throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), action + " Redis 响应为空");
            }
            if (result == 1) {
                log.info("[Redis幂等] {} 单据已处理，跳过重复操作: key={}", action, keys.get(0));
                return;
            }
            if (result == 0) {
                return;
            }
            if (reserveScript && result == -2) {
                throw new BusinessException(ResultCode.STOCK_NOT_ENOUGH);
            }
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), action + "参数非法");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), action + "被中断");
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }
}
