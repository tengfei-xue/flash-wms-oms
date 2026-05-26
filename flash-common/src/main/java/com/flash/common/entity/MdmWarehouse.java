package com.flash.common.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 仓库/前置仓主数据表 {@code mdm_warehouse}
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mdm_warehouse")
public class MdmWarehouse extends AuditEntity {

    /**
     * 仓库编码
     */
    private String warehouseCode;

    /**
     * 仓库名称
     */
    private String warehouseName;

    /**
     * 仓库类型：1前置仓 2门店仓 3大仓
     */
    private Integer warehouseType;

    /**
     * 省
     */
    private String province;

    /**
     * 市
     */
    private String city;

    /**
     * 区
     */
    private String district;

    /**
     * 详细地址
     */
    private String address;

    /**
     * 联系人
     */
    private String contactName;

    /**
     * 联系电话
     */
    private String contactPhone;

    /**
     * 状态：1营业 0关闭
     */
    private Integer status;
}
