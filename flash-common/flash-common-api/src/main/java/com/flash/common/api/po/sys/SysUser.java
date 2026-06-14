package com.flash.common.api.po.sys;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.core.data.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 系统用户主数据模型
 * <p>
 * 映射数据库表 sys_user。包含登录账号、密码摘要及基础联系信息。
 * 密码采用 BCrypt 强哈希存储，绝不允许明文。
 * 由于系统用户不涉及秒杀等高频竞争修改，直接继承基础的 BaseEntity 即可（无乐观锁）。
 * </p>
 *
 * @author System
 * @since 1.0.0
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class SysUser extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /**
     * 主键 ID
     * <p>自增主键，分布式部署时建议切换为雪花算法</p>
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 登录用户名
     * <p>唯一索引 (uk_username)，不可重复</p>
     */
    private String username;

    /**
     * 密码
     * <p>经 BCrypt 加密的字符串，脱库也无法被轻易破解</p>
     */
    private String password;

    /**
     * 用户昵称/真实姓名
     */
    private String nickname;

    /**
     * 手机号
     * <p>普通索引 (idx_phone)</p>
     */
    private String phone;

    /**
     * 账号状态
     * <p>1：启用，0：禁用。被禁用的账号在 Auth 拦截层会被强制拦截并要求下线</p>
     */
    private Integer status;
}
