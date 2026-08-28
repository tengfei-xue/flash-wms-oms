package com.flash.common.api.dto.inventory;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 批量库存预占请求（OMS → WMS：POST /inventory/reserve/batch）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@Schema(description = "批量库存预占请求")
public class StockReserveBatchRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotNull(message = "warehouseId 不能为空")
    @Schema(description = "履约仓库 ID")
    private Long warehouseId;

    @NotBlank(message = "orderNo 不能为空")
    @Schema(description = "内部订单号")
    private String orderNo;

    @Schema(description = "订单头 ID")
    private Long orderId;

    @Schema(description = "操作人 ID；空则 WMS 从 SecurityContext 解析，仍无则记 0（系统）")
    private Long operatorId;

    @NotEmpty(message = "预占明细不能为空")
    @Valid
    @Schema(description = "预占明细行")
    private List<ReserveLineItem> lines;
}
