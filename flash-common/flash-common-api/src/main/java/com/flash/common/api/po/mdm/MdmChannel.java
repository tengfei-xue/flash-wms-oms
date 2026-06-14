package com.flash.common.api.po.mdm;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.core.data.TimeAuditEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 销售渠道字典主数据模型
 * <p>
 * 映射数据库表 mdm_channel。维护即时零售全渠道订单来源，
 * 如美团闪购 (MEITUAN)、饿了么 (ELEME)、京东到家 (JDDJ)、自营小程序 (SELF) 等。
 * 渠道配置为低频变更主数据，继承 TimeAuditEntity 实现软删除与时间审计
 * （该表 schema 不含 create_by / update_by 操作人列）。
 * </p>
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mdm_channel")
public class MdmChannel extends TimeAuditEntity {

    private static final long serialVersionUID = 1L;

    /**
     * 主键 ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 渠道编码
     * <p>唯一索引 (uk_channel_code)，OMS 订单路由与对账的核心标识</p>
     */
    private String channelCode;

    /**
     * 渠道名称
     * <p>面向运营后台及报表展示的中文名称</p>
     */
    private String channelName;

    /**
     * 渠道状态
     * <p>1：启用，0：停用。停用后该渠道不再接收新订单</p>
     */
    private Integer status;
}
