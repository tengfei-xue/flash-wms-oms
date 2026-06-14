package com.flash.oms.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.flash.common.core.data.OptimisticLockEntity;
import com.flash.oms.enums.OrderStatus;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单头表 {@code oms_order}
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("oms_order")
public class OmsOrder extends OptimisticLockEntity {
    /**
     * 主键
     */
    private Long id;

    /**
     * 内部订单号
     */
    private String orderNo;

    /**
     * 渠道编码
     */
    private String channelCode;

    /**
     * 平台订单号（美团/饿了么等）
     */
    private String platformOrderNo;

    /**
     * 履约仓库ID
     */
    private Long warehouseId;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 订单状态
     */
    @TableField("order_status")
    private OrderStatus orderStatus;

    /**
     * 支付状态：0待付 1已付 2已退
     */
    private Integer payStatus;

    /**
     * 订单总额
     */
    private BigDecimal totalAmount;

    /**
     * 实付金额
     */
    private BigDecimal payAmount;

    /**
     * 优惠金额
     */
    private BigDecimal discountAmount;

    /**
     * 配送费
     */
    private BigDecimal deliveryFee;

    /**
     * 商品行数
     */
    private Integer itemCount;

    /**
     * 商品总件数
     */
    private Integer totalQty;

    /**
     * 支付时间
     */
    private LocalDateTime payTime;

    /**
     * 期望送达时间
     */
    private LocalDateTime expectDeliveryTime;

    /**
     * 签收时间
     */
    private LocalDateTime signTime;

    /**
     * 取消原因
     */
    private String cancelReason;

    /**
     * 备注
     */
    private String remark;

    /**
     * 乐观锁版本号
     */
    @Version
    private Integer version;

    /** 状态模式兼容：读写 orderStatus */
    public OrderStatus getStatus() {
        return orderStatus;
    }

    public void setStatus(OrderStatus status) {
        this.orderStatus = status;
    }
}
