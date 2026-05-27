package com.flash.wms.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.wms.entity.WmsInventory;
import com.flash.wms.mapper.InventoryMapper;
import com.flash.wms.service.inventory.RedisStockService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Spring Boot 启动时将数据库可用库存同步到 Redis
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InventoryRedisInitializer {

    private final InventoryMapper inventoryMapper;
    private final RedisStockService redisStockService;

    /**
     * 将所有库存数据同步到 Redis
     */
    @PostConstruct  // 启动时执行
    public void syncAllToRedis() {
        // 从数据库中获取所有库存数据
        List<WmsInventory> inventories = inventoryMapper.selectList(new LambdaQueryWrapper<>());
        for (WmsInventory inventory : inventories) {
            // 将库存数据同步到 Redis
            redisStockService.syncAvailableToRedis(
                    inventory.getWarehouseId(), inventory.getSkuCode(), inventory.getAvailableQty());
        }
        log.info("启动 Redis 库存同步完成，共 {} 条", inventories.size());
    }
}
