package com.flash.wms.dto.inventory;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class InventoryCreateRequest {

    @NotNull(message = "warehouseId 不能为空")
    private Long warehouseId;

    @NotBlank(message = "skuCode 不能为空")
    private String skuCode;

    @Min(value = 0, message = "物理库存不能为负")
    private int physicalQty;

    @Min(value = 0, message = "可用库存不能为负")
    private int availableQty;

    @Min(value = 0, message = "锁定库存不能为负")
    private int lockedQty;

    @Min(value = 0, message = "安全库存不能为负")
    private int safetyStock;
}
