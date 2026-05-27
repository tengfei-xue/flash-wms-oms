package com.flash.wms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 库存统计响应DTO
 */
@Data
@AllArgsConstructor
public class InventoryStatsResponse {

    private Long warehouseId;
    private String skuCode;
    private String skuName;
    private int physicalQty;
    private int lockedQty;
    private int availableQty;
    // Redis可用库存
    private int redisAvailableQty;
    // 日均销售量
    private double dailySalesVelocity;
}
