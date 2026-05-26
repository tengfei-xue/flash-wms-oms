package com.flash.common.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * SKU商品主数据表 {@code mdm_sku}
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mdm_sku")
public class MdmSku extends AuditEntity {

    /**
     * SKU编码（对外/API/Redis Key）
     */
    private String skuCode;

    /**
     * 商品名称
     */
    private String skuName;

    /**
     * 类目编码
     */
    private String categoryCode;

    /**
     * 计量单位
     */
    private String unit;

    /**
     * 保质期天数
     */
    private Integer shelfLifeDays;

    /**
     * 是否生鲜：1是 0否
     */
    private Integer isFresh;

    /**
     * 条码
     */
    private String barCode;

    /**
     * 参考售价
     */
    private BigDecimal salePrice;

    /**
     * 状态：1上架 0下架
     */
    private Integer status;
}
