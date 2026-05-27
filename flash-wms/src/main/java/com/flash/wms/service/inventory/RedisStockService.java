package com.flash.wms.service.inventory;

import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.wms.dto.inventory.ReserveLineItem;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.mapper.InventoryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Redis 库存操作：Key 存可用库存，批量 Lua 保证原子预占/回滚
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RedisStockService {

    private static final String STOCK_KEY_PREFIX = "flash:stock:";

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisScript<Long> stockReserveBatchScript;
    private final RedisScript<Long> stockReleaseBatchScript;
    private final RedissonClient redissonClient;
    private final InventoryMapper inventoryMapper;

    /**
     * 构建库存 Key
     */
    public String buildStockKey(Long warehouseId, String skuCode) {
        return STOCK_KEY_PREFIX + warehouseId + ":" + skuCode;
    }

    /**
     * 批量扣减可用库存，任一 SKU 不足则全部不扣
     */
    public void batchDeductAvailable(Long warehouseId, List<ReserveLineItem> lines) {
        if (lines.isEmpty()) {
            return;
        }
        // 构建 keys 和 args 为 Lua 脚本输入
        List<String> keys = new ArrayList<>(); // 所有 SKU 的库存 Key
        List<String> args = new ArrayList<>(); // 每个 SKU 扣减的数量
        for (ReserveLineItem line : lines) {
            keys.add(buildStockKey(warehouseId, line.getSkuCode()));
            args.add(String.valueOf(line.getQuantity()));
        }
        // 执行 Lua 脚本
        executeBatchScript(warehouseId, lines.get(0).getSkuCode(), stockReserveBatchScript, keys, args, "批量预占");
    }

    /**
     * 批量回加可用库存（DB 失败或订单取消时补偿）
     */
    public void batchIncrAvailable(Long warehouseId, List<ReserveLineItem> lines) {
        if (lines.isEmpty()) {
            return;
        }
        // 构建 keys 和 args 为 Lua 脚本输入
        List<String> keys = new ArrayList<>(); // 所有 SKU 的库存 Key
        List<String> args = new ArrayList<>(); // 每个 SKU 回加的数量
        for (ReserveLineItem line : lines) {
            keys.add(buildStockKey(warehouseId, line.getSkuCode()));
            args.add(String.valueOf(line.getQuantity()));
        }
        executeBatchScript(warehouseId, lines.get(0).getSkuCode()/*这里使用第一个 SKU 的 skuCode 作为锁的标识是因为所有 SKU 的库存操作是串行的*/, stockReleaseBatchScript, keys, args, "批量回滚");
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

    /**
     * 全量将 DB 可用库存写入 Redis
     */
    public int syncAllFromDb() {
        List<WmsInventory> list = inventoryMapper.selectList(new LambdaQueryWrapper<>());
        for (WmsInventory inv : list) {
            // 将单个 SKU 的可用库存同步写入 Redis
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
     * 执行批量库存扣减的 Lua 脚本
     */
    private void executeBatchScript(Long warehouseId, String skuCodeForLock, RedisScript<Long> script,
                                    List<String> keys, List<String> args, String action) {
        // 构建锁的 Key
        String lockKey = "flash:lock:stock:batch:" + warehouseId;
        // 获取锁
        RLock lock = redissonClient.getLock(lockKey);
        try {
            // 尝试获取锁，最多等待 3 秒，锁持有时间为 15 秒
            if (!lock.tryLock(3, 15, TimeUnit.SECONDS)) {
                throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), action + "繁忙，请稍后重试");
            }
            // 执行 Lua 脚本进行批量扣减
            Long result = stringRedisTemplate.execute(script, keys, args.toArray());
            if (result == null || result < 0) {
                throw new BusinessException(ResultCode.STOCK_NOT_ENOUGH);
            }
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
