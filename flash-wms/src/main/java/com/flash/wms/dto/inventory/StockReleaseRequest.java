package com.flash.wms.dto.inventory;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class StockReleaseRequest {

    @NotBlank(message = "orderNo 不能为空")
    private String orderNo;

    private String reason;
}
