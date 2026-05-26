package com.flash.wms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class InventoryStatsResponse {

    private Long warehouseId;
    private String skuCode;
    private String skuName;
    private int physicalQty;
    private int lockedQty;
    private int availableQty;
    private int redisAvailableQty;
    private double dailySalesVelocity;
}
