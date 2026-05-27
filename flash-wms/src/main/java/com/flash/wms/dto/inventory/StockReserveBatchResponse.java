package com.flash.wms.dto.inventory;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockReserveBatchResponse {

    private String orderNo;
    private Long warehouseId;
    private List<LineResult> lines;

    @Data
    @AllArgsConstructor
    public static class LineResult {
        private String skuCode;
        // 剩余可用库存
        private int remainingAvailable;
    }
}
