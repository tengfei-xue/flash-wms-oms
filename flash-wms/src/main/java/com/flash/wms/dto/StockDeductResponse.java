package com.flash.wms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class StockDeductResponse {

    private String skuId;
    private int remainingStock;
}
