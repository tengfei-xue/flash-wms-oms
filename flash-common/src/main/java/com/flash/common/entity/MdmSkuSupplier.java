package com.flash.common.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * SKU供应商关系表 {@code mdm_sku_supplier}
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mdm_sku_supplier")
public class MdmSkuSupplier extends LogicDeleteEntity {

    /**
     * SKU主键
     */
    private Long skuId;

    /**
     * 供应商主键
     */
    private Long supplierId;

    /**
     * 是否主供：1是 0否
     */
    private Integer isPrimary;

    /**
     * 到货周期（天），空则取供应商默认
     */
    private Integer leadTimeDays;

    /**
     * 采购价
     */
    private BigDecimal purchasePrice;
}
