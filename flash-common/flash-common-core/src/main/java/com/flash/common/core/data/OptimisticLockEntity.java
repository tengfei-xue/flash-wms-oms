package com.flash.common.core.data;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 高频资产 PO 底座：在 BaseEntity 上追加乐观锁
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@EqualsAndHashCode(callSuper = true)
public abstract class OptimisticLockEntity extends BaseEntity {

    @Version
    @TableField(fill = FieldFill.INSERT)
    private Integer version;
}
