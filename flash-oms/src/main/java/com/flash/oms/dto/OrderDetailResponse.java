package com.flash.oms.dto;

import com.flash.oms.enums.OrderStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 订单详情响应
 */
@Data
@AllArgsConstructor
public class OrderDetailResponse {

    /**
     * 订单号
     */
    private String orderNo;
    /**
     * 渠道编码
     */
    private String channelCode;
    /**
     * 平台订单号
     */
    private String platformOrderNo;
    /**
     * 仓库ID
     */
    private Long warehouseId;
    /**
     * 用户ID
     */
    private Long userId;
    /**
     * 订单状态
     */
    private OrderStatus status;
    /**
     * 支付状态
     */
    private Integer payStatus;
    /**
     * 订单总金额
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
     * 订单行列表
     */
    private List<OrderItemLineResponse> items;
}
