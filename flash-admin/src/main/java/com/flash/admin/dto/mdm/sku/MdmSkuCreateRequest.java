package com.flash.admin.dto.mdm.sku;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class MdmSkuCreateRequest {

    @NotBlank(message = "SKU编码不能为空")
    private String skuCode;

    @NotBlank(message = "商品名称不能为空")
    private String skuName;

    private String categoryCode;
    private String unit;
    private Integer shelfLifeDays;
    private Integer isFresh;
    private String barCode;

    @NotNull(message = "售价不能为空")
    private BigDecimal salePrice;

    @NotNull(message = "状态不能为空")
    private Integer status;
}
