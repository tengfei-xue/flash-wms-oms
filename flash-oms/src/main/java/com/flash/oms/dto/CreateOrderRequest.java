package com.flash.oms.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class CreateOrderRequest {

    @NotNull(message = "userId 不能为空")
    private Long userId;

    @NotBlank(message = "skuId 不能为空")
    private String skuId;

    @Min(value = 1, message = "数量必须大于 0")
    private int quantity;
}
