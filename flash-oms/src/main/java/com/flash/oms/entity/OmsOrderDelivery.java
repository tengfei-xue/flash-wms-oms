package com.flash.oms.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.core.data.TimeAuditEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 订单配送履约表 {@code oms_order_delivery}
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("oms_order_delivery")
public class OmsOrderDelivery extends TimeAuditEntity {

    /**
     * 主键（updateById 依赖此字段；缺失会导致 Invalid bound statement）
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
     * 收货人姓名
     */
    private String receiverName;

    /**
     * 收货人电话
     */
    private String receiverPhone;

    /**
     * 省
     */
    private String receiverProvince;

    /**
     * 市
     */
    private String receiverCity;

    /**
     * 区
     */
    private String receiverDistrict;

    /**
     * 详细地址
     */
    private String receiverAddress;

    /**
     * 经度
     */
    private BigDecimal receiverLng;

    /**
     * 纬度
     */
    private BigDecimal receiverLat;

    /**
     * 骑手姓名
     */
    private String riderName;

    /**
     * 骑手电话
     */
    private String riderPhone;

    /**
     * 配送状态：WAIT_RIDER/DELIVERING/SIGNED
     */
    private String deliveryStatus;

    /**
     * 最新物流描述
     */
    private String latestTrackMsg;
}
