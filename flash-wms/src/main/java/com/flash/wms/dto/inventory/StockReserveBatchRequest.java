package com.flash.wms.dto.inventory;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 批量预占请求
 */
@Data
public class StockReserveBatchRequest {

    @NotNull(message = "warehouseId 不能为空")
    private Long warehouseId;

    @NotBlank(message = "orderNo 不能为空")
    private String orderNo;


    private Long orderId;

    @NotEmpty(message = "预占明细不能为空")
    @Valid
    private List<ReserveLineItem> lines;
}
