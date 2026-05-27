package com.flash.wms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 库存预占结果
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockReserveResponse {

    private Long warehouseId;
    private String skuCode;
    /** 预占后剩余可用库存 */
    private int remainingStock;
}
