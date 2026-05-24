package com.flash.oms.order.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.entity.BaseEntity;
import com.flash.oms.order.enums.OrderStatus;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("oms_order")
public class Order extends BaseEntity {

    private String orderNo;
    private Long userId;
    private String skuId;
    private Integer quantity;
    private OrderStatus status;
    private BigDecimal totalAmount;
}
