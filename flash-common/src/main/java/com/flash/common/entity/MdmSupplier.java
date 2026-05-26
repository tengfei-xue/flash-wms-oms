package com.flash.common.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 供应商主数据表 {@code mdm_supplier}
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mdm_supplier")
public class MdmSupplier extends LogicDeleteEntity {

    /**
     * 供应商编码
     */
    private String supplierCode;

    /**
     * 供应商名称
     */
    private String supplierName;

    /**
     * 默认到货周期（天）
     */
    private Integer leadTimeDays;

    /**
     * 联系电话
     */
    private String contactPhone;

    /**
     * 状态：1启用 0停用
     */
    private Integer status;
}
