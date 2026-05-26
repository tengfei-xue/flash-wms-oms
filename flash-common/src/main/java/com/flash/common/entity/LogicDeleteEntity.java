package com.flash.common.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 带逻辑删除的审计父类。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public abstract class LogicDeleteEntity extends BaseEntity {

    /**
     * 逻辑删除：0否 1是
     */
    @TableLogic
    private Integer deleted;
}
