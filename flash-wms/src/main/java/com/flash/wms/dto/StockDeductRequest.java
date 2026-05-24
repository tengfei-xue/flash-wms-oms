package com.flash.wms.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class StockDeductRequest {

    @NotBlank(message = "skuId 不能为空")
    private String skuId;

    @Min(value = 1, message = "扣减数量必须大于 0")
    private int quantity;
}
