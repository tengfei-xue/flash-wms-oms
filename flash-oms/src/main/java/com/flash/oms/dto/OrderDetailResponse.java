package com.flash.oms.dto;

import com.flash.oms.order.enums.OrderStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
public class OrderDetailResponse {

    private String orderNo;
    private Long userId;
    private String skuId;
    private Integer quantity;
    private OrderStatus status;
    private BigDecimal totalAmount;
}
