package com.flash.oms.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.core.data.TimeAuditEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 订单行表 {@code oms_order_item}
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("oms_order_item")
public class OmsOrderItem extends TimeAuditEntity {
    /**
     * 主键
     */
    private Long id;

    /**
     * 订单头ID
     */
    private Long orderId;

    /**
     * 订单号（冗余）
     */
    private String orderNo;

    /**
     * 行号
     */
    private Integer lineNo;

    /**
     * SKU主键（库内关联）
     */
    private Long skuId;

    /**
     * SKU编码（下单快照）
     */
    private String skuCode;

    /**
     * 商品名称（下单快照）
     */
    private String skuName;

    /**
     * 成交单价
     */
    private BigDecimal unitPrice;

    /**
     * 购买数量
     */
    private Integer quantity;

    /**
     * 行金额
     */
    private BigDecimal lineAmount;

    /**
     * 行状态：下单创建时的默认态（未发生退款/取消）
     */
    public static final String STATUS_NORMAL = "NORMAL";
    public static final String STATUS_REFUND = "REFUND";
    public static final String STATUS_CANCEL = "CANCEL";

    /**
     * 行状态：NORMAL/REFUND/CANCEL
     */
    private String itemStatus;
}
