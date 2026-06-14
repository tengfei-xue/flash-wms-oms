package com.flash.admin.dto.mdm.sku;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class MdmSkuUpdateRequest {

    private String skuName;
    private String categoryCode;
    private String unit;
    private Integer shelfLifeDays;
    private Integer isFresh;
    private String barCode;
    private BigDecimal salePrice;
    private Integer status;
}
