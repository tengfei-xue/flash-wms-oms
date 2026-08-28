package com.flash.wms.service.inventory;

import com.flash.wms.entity.WmsInventory;
import com.flash.wms.mapper.InventoryMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Redis 库存读路径：缺 key lazy sync、真 0 不回源
 */
@ExtendWith(MockitoExtension.class)
class RedisStockServiceTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private RedisScript<Long> stockReserveBatchScript;
    @Mock
    private RedisScript<Long> stockReleaseBatchScript;
    @Mock
    private RedisScript<Long> stockCompensateBatchScript;
    @Mock
    private RedisScript<Long> stockCompensateReleaseBatchScript;
    @Mock
    private RedissonClient redissonClient;
    @Mock
    private InventoryMapper inventoryMapper;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private RedisStockService redisStockService;

    @BeforeEach
    void setUp() {
        // 多个 RedisScript 同类型，手动构造避免 @InjectMocks 注入歧义
        redisStockService = new RedisStockService(
                stringRedisTemplate,
                stockReserveBatchScript,
                stockReleaseBatchScript,
                stockCompensateBatchScript,
                stockCompensateReleaseBatchScript,
                redissonClient,
                inventoryMapper);
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    /** 缺 key 时回源 DB 写回 Redis，再返回可用量 */
    @Test
    void getRedisAvailable_missingKey_syncsFromDbAndReturns() {
        Long warehouseId = 1L;
        String skuCode = "SKU001";
        String key = "flash:stock:1:SKU001";

        // 首次缺 key；sync 后再读到 DB 写回值
        when(valueOperations.get(key)).thenReturn(null, "100");

        WmsInventory inv = new WmsInventory();
        inv.setWarehouseId(warehouseId);
        inv.setSkuCode(skuCode);
        inv.setAvailableQty(100);
        when(inventoryMapper.selectOne(any())).thenReturn(inv);

        int available = redisStockService.getRedisAvailable(warehouseId, skuCode);

        assertEquals(100, available);
        verify(inventoryMapper).selectOne(any());
        verify(valueOperations).set(eq(key), eq("100"));
    }

    /** key 存在且为真 0：直接返回 0，不触发 DB sync */
    @Test
    void getRedisAvailable_trueZero_doesNotSync() {
        String key = "flash:stock:1:SKU001";
        when(valueOperations.get(key)).thenReturn("0");

        int available = redisStockService.getRedisAvailable(1L, "SKU001");

        assertEquals(0, available);
        verify(inventoryMapper, never()).selectOne(any());
        verify(valueOperations, never()).set(anyString(), anyString());
    }
}
