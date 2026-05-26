package com.flash.common.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 带操作人审计 + 逻辑删除的父类（对应含 create_by / update_by / deleted 的表）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public abstract class AuditEntity extends LogicDeleteEntity {

    /**
     * 创建人ID
     */
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    /**
     * 更新人ID
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;
}
