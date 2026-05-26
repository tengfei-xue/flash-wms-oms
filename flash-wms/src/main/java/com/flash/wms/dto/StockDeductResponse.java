package com.flash.wms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockDeductResponse {

    private Long warehouseId;
    private String skuCode;
    private int remainingStock;
}
