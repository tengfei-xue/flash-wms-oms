package com.flash.wms.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class StockReserveRequest {

    @NotNull(message = "warehouseId 不能为空")
    private Long warehouseId;

    @NotBlank(message = "skuCode 不能为空")
    private String skuCode;

    @Min(value = 1, message = "数量必须大于 0")
    private int quantity;

    @NotBlank(message = "orderNo 不能为空")
    private String orderNo;
    private Long orderId;
    private Long orderItemId;
}
