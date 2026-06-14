package com.flash.common.api.po.sys;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.core.data.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 系统角色主数据模型
 * <p>
 * 映射数据库表 sys_role。定义平台 RBAC 权限体系中的角色维度，
 * 如 ADMIN、WAREHOUSE_OP、CS 等，与用户通过 sys_user_role 关联表绑定。
 * 角色配置变更频率极低，不涉及高并发竞争写入，继承无乐观锁底座 BaseEntity。
 * </p>
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_role")
public class SysRole extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /**
     * 主键 ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 角色编码
     * <p>唯一索引 (uk_role_code)，如 ADMIN / WAREHOUSE_OP / CS，用于 JWT 载荷与接口鉴权</p>
     */
    private String roleCode;

    /**
     * 角色名称
     * <p>面向运营后台展示的中文名称，如「系统管理员」「仓管员」</p>
     */
    private String roleName;

    /**
     * 角色状态
     * <p>1：启用，0：禁用。禁用后绑定该角色的用户将失去对应权限</p>
     */
    private Integer status;

    /**
     * 备注说明
     * <p>角色的业务用途或权限范围描述，便于运维审计</p>
     */
    private String remark;
}
