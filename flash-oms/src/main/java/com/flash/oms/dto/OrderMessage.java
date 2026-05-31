package com.flash.oms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单消息
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderMessage implements Serializable {

    private static final long serialVersionUID = 1L;
    /**
     * 订单号
     */
    private String orderNo;
    /**
     * 用户ID
     */
    private Long userId;
    /**
     * 仓库ID
     */
    private Long warehouseId;
    /**
     * 渠道编码
     */
    private String channelCode;
    /**
     * 平台订单号
     */
    private String platformOrderNo;

    /**
     * 订单行（支持一单多品）
     */
    private List<Line> lines;

    /**
     * 优惠金额（订单级）
     */
    private BigDecimal discountAmount;

    /**
     * 配送费
     */
    private BigDecimal deliveryFee;

    /**
     * 渠道实付金额（对账用，与渠道行快照价核算结果比对）
     */
    private BigDecimal channelPayAmount;

    /**
     * 渠道侧下单时间（价格快照生效时点，用于审计）
     */
    private LocalDateTime channelOrderTime;

    /**
     * 期望送达时间
     */
    private LocalDateTime expectDeliveryTime;

    /**
     * 备注
     */
    private String remark;
    /**
     * 收货人
     */
    private String receiverName;
    /**
     * 收货人电话
     */
    private String receiverPhone;
    /**
     * 收货地址
     */
    private String receiverAddress;

    private String receiverProvince;
    private String receiverCity;
    private String receiverDistrict;
    private BigDecimal receiverLng;
    private BigDecimal receiverLat;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Line implements Serializable {
        private String skuCode;
        private int quantity;
        /** 渠道下单时成交单价快照（对账基准，非 MDM 实时价） */
        private BigDecimal channelUnitPrice;
    }
}
