package com.flash.common.api.dto.inventory;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;

/**
 * 单笔库存预占请求（WMS：POST /inventory/reserve）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@Schema(description = "单笔库存预占请求")
public class StockReserveRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotNull(message = "warehouseId 不能为空")
    @Schema(description = "仓库 ID")
    private Long warehouseId;

    @NotBlank(message = "skuCode 不能为空")
    @Schema(description = "SKU 编码")
    private String skuCode;

    @Min(value = 1, message = "数量必须大于 0")
    @Schema(description = "预占数量")
    private int quantity;

    @NotBlank(message = "orderNo 不能为空")
    @Schema(description = "订单号")
    private String orderNo;

    @Schema(description = "订单头 ID")
    private Long orderId;

    @Schema(description = "订单行 ID")
    private Long orderItemId;
}
