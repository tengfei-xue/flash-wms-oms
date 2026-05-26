package com.flash.oms.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class CreateOrderRequest {

    @NotNull(message = "userId 不能为空")
    private Long userId;

    private Long warehouseId = 1L;

    private String channelCode = "SELF";

    private String platformOrderNo;

    @NotBlank(message = "skuCode 不能为空")
    private String skuCode;

    @Min(value = 1, message = "数量必须大于 0")
    private int quantity;

    private String receiverName = "默认收货人";
    private String receiverPhone = "13800000000";
    private String receiverAddress = "待填写详细地址";
}
