package com.flash.wms.dto.inventory;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class StockAdjustRequest {

    @NotNull(message = "warehouseId 不能为空")
    private Long warehouseId;

    @NotBlank(message = "skuCode 不能为空")
    private String skuCode;

    private int adjustPhysical;
    private int adjustLocked;
    private int adjustAvailable;

    @NotBlank(message = "bizNo 不能为空")
    private String bizNo;

    @NotBlank(message = "调整原因不能为空")
    private String reason;
}
