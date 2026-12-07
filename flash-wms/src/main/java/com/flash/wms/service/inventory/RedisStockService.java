package com.flash.wms.service.inventory;

import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.api.dto.inventory.ReserveLineItem;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.mapper.InventoryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Redis 库存操作：Key 存可用库存，批量 Lua 保证原子预占/回滚，orderNo 单据级幂等。
 *
 * 锁策略：本类不再自行加锁。锁粒度已下沉至 SKU 维度，由上层
 * {@link com.flash.wms.service.support.StockLockSupport} 统一持有，
 * 避免整仓锁造成的吞吐上限。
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
    private final RedisScript<Long> stockCompensateReleaseBatchScript;
    private final InventoryMapper inventoryMapper;

    /**
     * 构建库存 Key
     */
    public String buildStockKey(Long warehouseId, String skuCode) {
        return STOCK_KEY_PREFIX + warehouseId + ":" + skuCode;
    }

    /**
     * 批量扣减可用库存，任一 SKU 不足则全部不扣；同一 orderNo 幂等重入直接成功。
     *
     * @return true 表示本次为首次真实扣减（需继续做 DB 落账）；
     *         false 表示幂等重入（Redis 已扣过，DB 落账应走幂等分支，不重复写）
     */
    public boolean batchDeductAvailable(Long warehouseId, String orderNo, List<ReserveLineItem> lines) {
        if (lines.isEmpty()) {
            return false;
        }
        requireOrderNo(orderNo);
        // 缺 key 时 Lua 会把缺失当成 0，预占前先 lazy sync，避免假 STOCK_NOT_ENOUGH
        ensureStockKeysPresent(warehouseId, lines);
        // 构建 Lua 脚本的 Key 列表，第一个key为幂等标记，后续key为每个SKU的库存key
        List<String> keys = buildScriptKeys(RESERVE_DONE_PREFIX + orderNo, warehouseId, lines);
        // 构建 Lua 脚本的参数列表，参数为每个SKU的预占数量
        List<String> args = buildQuantityArgs(lines);
        // 执行 Lua 脚本
        return executeBatchScript(stockReserveBatchScript, keys, args, "批量预占", true);
    }

    /**
     * 批量回加可用库存（订单取消释放），同一 orderNo 幂等重入直接成功
     *
     * @return true 表示本次为首次真实回加；false 表示幂等重入
     */
    public boolean batchIncrAvailable(Long warehouseId, String orderNo, List<ReserveLineItem> lines) {
        if (lines.isEmpty()) {
            return false;
        }
        requireOrderNo(orderNo);
        // 构建 Lua 脚本的 Key 列表，第一个key为幂等标记，后续key为每个SKU的库存key
        List<String> keys = buildScriptKeys(RELEASE_DONE_PREFIX + orderNo, warehouseId, lines);
        // 构建 Lua 脚本的参数列表，参数为每个SKU的释放数量
        List<String> args = buildQuantityArgs(lines);
        // 执行 Lua 脚本
        return executeBatchScript(stockReleaseBatchScript, keys, args, "批量释放", false);
    }

    /**
     * 预占 DB 失败补偿：回加 Redis 并清除预占幂等标记，允许 OMS 超时重试再次预占
     */
    public void batchCompensateReserve(Long warehouseId, String orderNo, List<ReserveLineItem> lines) {
        if (lines.isEmpty()) {
            return;
        }
        requireOrderNo(orderNo);
        // 构建 Lua 脚本的 Key 列表，第一个key为幂等标记，后续key为每个SKU的库存key
        List<String> keys = buildScriptKeys(RESERVE_DONE_PREFIX + orderNo, warehouseId, lines);
        // 构建 Lua 脚本的参数列表，参数为每个SKU的预占数量
        List<String> args = buildQuantityArgs(lines);
        // 执行 Lua 脚本
        executeBatchScript(stockCompensateBatchScript, keys, args, "预占补偿", false);
    }

    /**
     * 释放 DB 失败补偿：扣回 Redis（撤销 INCRBY）并清除 release:done，避免 Redis 永久多货
     */
    public void batchCompensateRelease(Long warehouseId, String orderNo, List<ReserveLineItem> lines) {
        if (lines.isEmpty()) {
            return;
        }
        requireOrderNo(orderNo);
        List<String> keys = buildScriptKeys(RELEASE_DONE_PREFIX + orderNo, warehouseId, lines);
        List<String> args = buildQuantityArgs(lines);
        executeBatchScript(stockCompensateReleaseBatchScript, keys, args, "释放补偿", false);
    }

    /**
     * 将单个 SKU 的可用库存同步写入 Redis
     */
    public void syncAvailableToRedis(Long warehouseId, String skuCode, int availableQty) {
        stringRedisTemplate.opsForValue().set(buildStockKey(warehouseId, skuCode), String.valueOf(availableQty));
    }

    /**
     * 删除库存 Redis key（建账删除且三账为 0 时调用，避免幽灵 key）
     */
    public void deleteStockKey(Long warehouseId, String skuCode) {
        stringRedisTemplate.delete(buildStockKey(warehouseId, skuCode));
    }

    /**
     * 读取 Redis 可用库存。
     * key 不存在 ≠ 真 0：回源 DB 写回后再读；库存行不存在则抛 NOT_FOUND（与 syncOneFromDb 一致）。
     * key 存在且值为 0 时仍返回 0（真断货）。
     */
    public int getRedisAvailable(Long warehouseId, String skuCode) {
        String key = buildStockKey(warehouseId, skuCode);
        String value = stringRedisTemplate.opsForValue().get(key);
        if (value == null) {
            // lazy sync：flush / 冷启动后缺 key 时避免 AI stats / 读路径假断货
            syncOneFromDb(warehouseId, skuCode);
            value = stringRedisTemplate.opsForValue().get(key);
            if (value == null) {
                return 0;
            }
        }
        return Integer.parseInt(value);
    }

    /**
     * 预占前确保各 SKU 的 Redis key 存在；缺失则 syncOneFromDb 写回。
     * 库存行不存在时由 syncOneFromDb 抛 NOT_FOUND。
     */
    public void ensureStockKeysPresent(Long warehouseId, List<ReserveLineItem> lines) {
        for (ReserveLineItem line : lines) {
            String key = buildStockKey(warehouseId, line.getSkuCode());
            if (!Boolean.TRUE.equals(stringRedisTemplate.hasKey(key))) {
                syncOneFromDb(warehouseId, line.getSkuCode());
            }
        }
    }

    /**
     *  全量将 DB 可用库存写入 Redis
     */
    public int syncAllFromDb() {
        List<WmsInventory> list = inventoryMapper.selectList(new LambdaQueryWrapper<>());
        for (WmsInventory inv : list) {
            syncAvailableToRedis(inv.getWarehouseId(), inv.getSkuCode(), inv.getAvailableQty());
        }
        return list.size();
    }

    /**
     * 单个将 DB 可用库存写入 Redis
     */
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
     * 执行批量库存 Lua 脚本。
     *
     * 注意：锁不由本方法持有。锁粒度已下沉到 SKU 维度，由上层
     * {@link com.flash.wms.service.support.StockLockSupport#withSkuLocks} 统一加锁，
     * 避免整仓串行化（原整仓锁导致吞吐恒定 96 QPS 不随并发扩展）。
     *
     * @return true 表示首次执行成功（0），false 表示幂等重入（1）
     */
    private boolean executeBatchScript(RedisScript<Long> script,
                                       List<String> keys, List<String> args, String action,
                                       boolean reserveScript) {
        // 执行 Lua 脚本
        Long result = stringRedisTemplate.execute(script, keys, args.toArray());
        // 如果 Redis 响应为空，则抛出异常
        if (result == null) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), action + " Redis 响应为空");
        }
        // 如果 Redis 响应为 1，则表示幂等重入，跳过重复操作
        if (result == 1) {
            log.info("[Redis幂等] {} 单据已处理，跳过重复操作: key={}", action, keys.get(0));
            return false;
        }
        // 如果 Redis 响应为 0，则表示首次成功
        if (result == 0) {
            return true;
        }
        // 如果预占脚本且 Redis 响应为 -2，则表示库存不足
        if (reserveScript && result == -2) {
            throw new BusinessException(ResultCode.STOCK_NOT_ENOUGH);
        }
        throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), action + "参数非法");
    }
}
