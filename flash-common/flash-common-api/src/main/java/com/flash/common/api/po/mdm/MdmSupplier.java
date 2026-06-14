package com.flash.common.api.po.mdm;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.core.data.TimeAuditEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 供应商主数据模型
 * <p>
 * 映射数据库表 mdm_supplier。维护 SKU 采购来源的供应商档案，
 * 包含默认到货周期、联系方式及启用状态，供补货计划与采购模块引用。
 * 供应商档案变更频率低，继承 TimeAuditEntity 实现软删除与时间审计
 * （该表 schema 不含 create_by / update_by 操作人列）。
 * </p>
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mdm_supplier")
public class MdmSupplier extends TimeAuditEntity {

    private static final long serialVersionUID = 1L;

    /**
     * 主键 ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 供应商编码
     * <p>唯一索引 (uk_supplier_code)，采购与对账系统的全局标识</p>
     */
    private String supplierCode;

    /**
     * 供应商名称
     */
    private String supplierName;

    /**
     * 默认到货周期（天）
     * <p>补货计划计算安全库存时的基准 lead time，SKU 级可覆盖</p>
     */
    private Integer leadTimeDays;

    /**
     * 联系电话
     */
    private String contactPhone;

    /**
     * 供应商状态
     * <p>1：启用，0：停用。停用后不可作为新采购单的目标供应商</p>
     */
    private Integer status;
}
