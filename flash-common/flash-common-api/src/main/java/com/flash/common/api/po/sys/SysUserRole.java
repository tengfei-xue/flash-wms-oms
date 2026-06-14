package com.flash.common.api.po.sys;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户角色关联模型
 * <p>
 * 映射数据库表 sys_user_role。维护用户与角色之间的多对多关系，
 * 是 RBAC 权限体系的核心桥接表。该表为纯关联表，仅记录绑定关系及创建时间，
 * 不含逻辑删除与审计人字段，因此不继承 BaseEntity。
 * </p>
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@TableName("sys_user_role")
public class SysUserRole implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键 ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 用户 ID
     * <p>关联 sys_user.id，与 role_id 组成唯一索引 (uk_user_role)</p>
     */
    private Long userId;

    /**
     * 角色 ID
     * <p>关联 sys_role.id，普通索引 (idx_role_id) 支持按角色反查用户</p>
     */
    private Long roleId;

    /**
     * 绑定创建时间
     * <p>记录用户被授予该角色的时间点，用于权限变更审计</p>
     */
    private LocalDateTime createTime;
}
