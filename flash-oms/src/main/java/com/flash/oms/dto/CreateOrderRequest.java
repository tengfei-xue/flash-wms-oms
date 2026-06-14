package com.flash.oms.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 创建订单请求
 */
@Data
public class CreateOrderRequest {

    /**
     * 全局唯一订单幂等键：客户端生成，用于防连击、防重复提交与答复幂等
     */
    @NotBlank(message = "idempotentKey 不能为空")
    private String idempotentKey;

    @NotNull(message = "userId 不能为空")
    private Long userId;

    /** 履约仓库ID，默认 1 */
    private Long warehouseId = 1L;

    /** 渠道编码，默认 SELF */
    private String channelCode = "SELF";

    /** 平台订单号（美团/饿了么等） */
    private String platformOrderNo;

    /** 订单行：支持一单多品 */
    @NotEmpty(message = "items 不能为空")
    @Valid
    private List<Item> items;

    /** 优惠金额（订单级） */
    private BigDecimal discountAmount = BigDecimal.ZERO;

    /** 配送费 */
    private BigDecimal deliveryFee = BigDecimal.ZERO;

    /**
     *  渠道实付金额（对账用，与渠道行快照价核算结果比对）
     */
    @NotNull(message = "channelPayAmount 不能为空")
    private BigDecimal channelPayAmount;

    /** 渠道侧下单时间（价格快照时点，默认取提交时刻） */
    private LocalDateTime channelOrderTime;

    /** 期望送达时间 */
    private LocalDateTime expectDeliveryTime;

    /** 备注 */
    private String remark;

    /** 收货人信息（履约必填） */
    @NotBlank(message = "receiverName 不能为空")
    private String receiverName;
    @NotBlank(message = "receiverPhone 不能为空")
    private String receiverPhone;
    @NotBlank(message = "receiverProvince 不能为空")
    private String receiverProvince;
    @NotBlank(message = "receiverCity 不能为空")
    private String receiverCity;
    @NotBlank(message = "receiverDistrict 不能为空")
    private String receiverDistrict;
    @NotBlank(message = "receiverAddress 不能为空")
    private String receiverAddress;
    @NotNull(message = "receiverLng 不能为空")
    private BigDecimal receiverLng;
    @NotNull(message = "receiverLat 不能为空")
    private BigDecimal receiverLat;

    @Data
    public static class Item {
        @NotBlank(message = "skuCode 不能为空")
        private String skuCode;

        @Min(value = 1, message = "数量必须大于 0")
        private int quantity;

        /** 渠道成交单价快照（对账基准，禁止用 MDM 实时价替代） */
        @NotNull(message = "channelUnitPrice 不能为空")
        private BigDecimal channelUnitPrice;
    }
}
