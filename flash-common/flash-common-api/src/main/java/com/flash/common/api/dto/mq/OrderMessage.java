package com.flash.common.api.dto.mq;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单异步消息契约（OMS 生产 → MQ → OMS 消费，可扩展至 WMS/AI 订阅）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "订单异步消息")
public class OrderMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "内部订单号")
    private String orderNo;

    @Schema(description = "用户 ID")
    private Long userId;

    @Schema(description = "履约仓库 ID")
    private Long warehouseId;

    @Schema(description = "渠道编码")
    private String channelCode;

    @Schema(description = "平台订单号")
    private String platformOrderNo;

    @Schema(description = "订单行")
    private List<Line> lines;

    @Schema(description = "优惠金额")
    private BigDecimal discountAmount;

    @Schema(description = "配送费")
    private BigDecimal deliveryFee;

    @Schema(description = "渠道实付金额")
    private BigDecimal channelPayAmount;

    @Schema(description = "渠道下单时间")
    private LocalDateTime channelOrderTime;

    @Schema(description = "期望送达时间")
    private LocalDateTime expectDeliveryTime;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "收货人姓名")
    private String receiverName;

    @Schema(description = "收货人电话")
    private String receiverPhone;

    @Schema(description = "收货地址")
    private String receiverAddress;

    @Schema(description = "收货省")
    private String receiverProvince;

    @Schema(description = "收货市")
    private String receiverCity;

    @Schema(description = "收货区")
    private String receiverDistrict;

    @Schema(description = "收货经度")
    private BigDecimal receiverLng;

    @Schema(description = "收货纬度")
    private BigDecimal receiverLat;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "订单消息行")
    public static class Line implements Serializable {

        private static final long serialVersionUID = 1L;

        @Schema(description = "SKU 编码")
        private String skuCode;

        @Schema(description = "购买数量")
        private int quantity;

        @Schema(description = "渠道成交单价快照")
        private BigDecimal channelUnitPrice;
    }
}
