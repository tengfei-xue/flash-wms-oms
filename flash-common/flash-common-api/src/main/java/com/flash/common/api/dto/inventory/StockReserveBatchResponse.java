package com.flash.common.api.dto.inventory;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 批量库存预占响应（WMS → OMS）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "批量库存预占响应")
public class StockReserveBatchResponse implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "订单号")
    private String orderNo;

    @Schema(description = "仓库 ID")
    private Long warehouseId;

    @Schema(description = "各行预占结果")
    private List<LineResult> lines;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "单行预占结果")
    public static class LineResult implements Serializable {

        private static final long serialVersionUID = 1L;

        @Schema(description = "SKU 编码")
        private String skuCode;

        @Schema(description = "预占后剩余可用库存")
        private int remainingAvailable;
    }
}
