package com.flash.oms.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.core.data.TimeAuditEntity;
import com.flash.oms.enums.OrderStatus;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 订单状态流转日志表 {@code oms_order_status_log}
 */
@EqualsAndHashCode(callSuper = true)
@Data
@TableName("oms_order_status_log")
public class OmsOrderStatusLog extends TimeAuditEntity {

    /**
     * 主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 订单头ID
     */
    private Long orderId;

    /**
     * 订单号
     */
    private String orderNo;

    /**
     * 原状态
     */
    @TableField("from_status")
    private OrderStatus fromStatus;

    /**
     * 目标状态
     */
    @TableField("to_status")
    private OrderStatus toStatus;

    /**
     * 事件编码：PAY/ALLOCATE/PICK/PACK/DELIVER/SIGN/CANCEL
     */
    private String eventCode;

    /**
     * 操作人ID，0表示系统
     */
    private Long operatorId;

    /**
     * 操作人类型：SYSTEM/USER/RIDER/CS
     */
    private String operatorType;

    /**
     * 备注
     */
    private String remark;

    /**
     * 发生时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
