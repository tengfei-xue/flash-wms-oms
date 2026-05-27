package com.flash.wms.dto.inventory;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * DELIVERING 阶段出库确认
 */
@Data
public class StockConfirmRequest {

    @NotBlank(message = "orderNo 不能为空")
    private String orderNo;

    @NotNull(message = "warehouseId 不能为空")
    private Long warehouseId;

    private Long operatorId;
    private String remark;
}
