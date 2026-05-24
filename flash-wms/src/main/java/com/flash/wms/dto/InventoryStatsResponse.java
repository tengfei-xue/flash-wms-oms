package com.flash.wms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class InventoryStatsResponse {

    private String skuId;
    private String skuName;
    private int stock;
    private int redisStock;
    private double dailySalesVelocity;
}
