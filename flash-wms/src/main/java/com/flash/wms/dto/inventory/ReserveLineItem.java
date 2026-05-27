package com.flash.wms.dto.inventory;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ReserveLineItem {

    @NotBlank(message = "skuCode 不能为空")
    private String skuCode;

    @Min(value = 1, message = "数量必须大于 0")
    private int quantity;

    // 订单行ID
    private Long orderItemId;
}
