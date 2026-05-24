package com.flash.wms.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.wms.domain.Inventory;
import com.flash.wms.dto.InventoryStatsResponse;
import com.flash.wms.dto.StockDeductResponse;
import com.flash.wms.mapper.InventoryMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryService {

    private final InventoryMapper inventoryMapper;
    private final StockDeductService stockDeductService;

    @PostConstruct
    public void initRedisStock() {
        List<Inventory> inventories = inventoryMapper.selectList(new LambdaQueryWrapper<>());
        for (Inventory inventory : inventories) {
            stockDeductService.syncStockToRedis(inventory.getSkuId(), inventory.getStock());
            log.info("同步 Redis 库存: skuId={}, stock={}", inventory.getSkuId(), inventory.getStock());
        }
    }

    public StockDeductResponse deduct(String skuId, int quantity) {
        StockDeductResponse response = stockDeductService.deduct(skuId, quantity);
        deductMysqlStock(skuId, quantity);
        return response;
    }

    @Transactional
    public void deductMysqlStock(String skuId, int quantity) {
        Inventory inventory = inventoryMapper.selectOne(
                new LambdaQueryWrapper<Inventory>().eq(Inventory::getSkuId, skuId));
        if (inventory == null) {
            throw new BusinessException(ResultCode.NOT_FOUND.getCode(), "SKU 不存在");
        }
        if (inventory.getStock() < quantity) {
            throw new BusinessException(ResultCode.STOCK_NOT_ENOUGH);
        }
        inventory.setStock(inventory.getStock() - quantity);
        inventoryMapper.updateById(inventory);
    }

    public List<InventoryStatsResponse> listStats() {
        return inventoryMapper.selectList(new LambdaQueryWrapper<>()).stream()
                .map(inv -> new InventoryStatsResponse(
                        inv.getSkuId(),
                        inv.getSkuName(),
                        inv.getStock(),
                        stockDeductService.getRedisStock(inv.getSkuId()),
                        estimateDailySalesVelocity(inv.getSkuId())))
                .collect(Collectors.toList());
    }

    private double estimateDailySalesVelocity(String skuId) {
        // 骨架占位：后续接入真实销售统计
        return "SKU001".equals(skuId) ? 120.0 : 45.0;
    }
}
