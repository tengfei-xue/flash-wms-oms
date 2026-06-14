package com.flash.admin.dto.mdm.skusupplier;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class MdmSkuSupplierUpdateRequest {

    private Integer isPrimary;
    private Integer leadTimeDays;
    private BigDecimal purchasePrice;
}
