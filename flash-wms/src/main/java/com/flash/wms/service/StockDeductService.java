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

    public StockDeductResponse deduct(String skuId, int quantity) {
        String stockKey = STOCK_KEY_PREFIX + skuId;
        String lockKey = "flash:lock:stock:" + skuId;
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
            return new StockDeductResponse(skuId, remaining.intValue());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ResultCode.INTERNAL_ERROR.getCode(), "库存扣减被中断");
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    public void syncStockToRedis(String skuId, int stock) {
        stringRedisTemplate.opsForValue().set(STOCK_KEY_PREFIX + skuId, String.valueOf(stock));
    }

    public int getRedisStock(String skuId) {
        String value = stringRedisTemplate.opsForValue().get(STOCK_KEY_PREFIX + skuId);
        return value == null ? 0 : Integer.parseInt(value);
    }
}
