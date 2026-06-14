package com.flash.admin.dto.mdm.skusupplier;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class MdmSkuSupplierCreateRequest {

    @NotNull(message = "skuId 不能为空")
    private Long skuId;

    @NotNull(message = "supplierId 不能为空")
    private Long supplierId;

    private Integer isPrimary;
    private Integer leadTimeDays;
    private BigDecimal purchasePrice;
}
