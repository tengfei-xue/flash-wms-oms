package com.flash.common.api.po.mdm;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.core.data.TimeAuditEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * SKU 与供应商关系主数据模型
 * <p>
 * 映射数据库表 mdm_sku_supplier。维护 SKU 与供应商之间的多对多供货关系，
 * 支持主供标识、SKU 级到货周期及采购价覆盖。同一 SKU 可绑定多个供应商，
 * 但仅允许一个主供 (is_primary = 1)。继承 TimeAuditEntity 实现软删除与时间审计
 * （该表 schema 不含 create_by / update_by 操作人列）。
 * </p>
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mdm_sku_supplier")
public class MdmSkuSupplier extends TimeAuditEntity {

    private static final long serialVersionUID = 1L;

    /**
     * 主键 ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * SKU 主键
     * <p>关联 mdm_sku.id，与 supplier_id 组成唯一索引 (uk_sku_supplier)</p>
     */
    private Long skuId;

    /**
     * 供应商主键
     * <p>关联 mdm_supplier.id，普通索引 (idx_supplier_id) 支持按供应商反查 SKU</p>
     */
    private Long supplierId;

    /**
     * 是否主供
     * <p>1：是（默认主供），0：否（备选供应商）</p>
     */
    private Integer isPrimary;

    /**
     * SKU 级到货周期（天）
     * <p>为空时回退至 mdm_supplier.lead_time_days 默认值</p>
     */
    private Integer leadTimeDays;

    /**
     * 采购价
     * <p>该供应商对该 SKU 的协议采购单价，用于成本核算</p>
     */
    private BigDecimal purchasePrice;
}
