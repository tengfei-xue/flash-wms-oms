package com.flash.common.api.dto.inventory;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 单笔库存预占响应
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "单笔库存预占响应")
public class StockReserveResponse implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "仓库 ID")
    private Long warehouseId;

    @Schema(description = "SKU 编码")
    private String skuCode;

    @Schema(description = "预占后剩余可用库存")
    private int remainingStock;
}
