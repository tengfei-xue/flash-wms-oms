package com.flash.wms.service;

import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.wms.dto.StockDeductResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockDeductService {

    private static final String STOCK_KEY_PREFIX = "flash:stock:";

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisScript<Long> stockDeductScript;
    private final RedissonClient redissonClient;

    public String buildStockKey(Long warehouseId, String skuCode) {
        return STOCK_KEY_PREFIX + warehouseId + ":" + skuCode;
    }

    public StockDeductResponse deductAvailable(Long warehouseId, String skuCode, int quantity) {
        String stockKey = buildStockKey(warehouseId, skuCode);
        String lockKey = "flash:lock:stock:" + warehouseId + ":" + skuCode;
        RLock lock = redissonClient.getLock(lockKey);

        try {
            if (!lock.tryLock(3, 10, TimeUnit.SECONDS)) {
                throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), "库存扣减繁忙，请稍后重试");
            }
            Long remaining = stringRedisTemplate.execute(
                    stockDeductScript,
                    Collections.singletonList(stockKey),
                    String.valueOf(quantity));
            if (remaining == null || remaining < 0) {
                throw new BusinessException(ResultCode.STOCK_NOT_ENOUGH);
            }
            return new StockDeductResponse(warehouseId, skuCode, remaining.intValue());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), "库存扣减被中断");
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    public void syncAvailableToRedis(Long warehouseId, String skuCode, int availableQty) {
        stringRedisTemplate.opsForValue().set(buildStockKey(warehouseId, skuCode), String.valueOf(availableQty));
    }

    public int getRedisAvailable(Long warehouseId, String skuCode) {
        String value = stringRedisTemplate.opsForValue().get(buildStockKey(warehouseId, skuCode));
        return value == null ? 0 : Integer.parseInt(value);
    }
}
