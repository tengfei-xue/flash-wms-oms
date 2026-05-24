package com.flash.common.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public abstract class BaseEntity implements Serializable {

    // 主键，这里使用 type = IdType.AUTO 表示自增
    @TableId(type = IdType.AUTO)
    private Long id;

    // 创建时间 , 这里使用 fill = FieldFill.INSERT 表示插入时自动填充
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    // 更新时间 , 这里使用 fill = FieldFill.INSERT_UPDATE 表示插入和更新时自动填充
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    // 删除标志 , 这里使用 @TableLogic 表示逻辑删除
    @TableLogic
    private Integer deleted;
}
