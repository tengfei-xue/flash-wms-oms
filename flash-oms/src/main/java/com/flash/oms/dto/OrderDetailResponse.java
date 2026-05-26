package com.flash.oms.dto;

import com.flash.oms.enums.OrderStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@AllArgsConstructor
public class OrderDetailResponse {

    private String orderNo;
    private String channelCode;
    private String platformOrderNo;
    private Long warehouseId;
    private Long userId;
    private OrderStatus status;
    private Integer payStatus;
    private BigDecimal totalAmount;
    private List<OrderItemLineResponse> items;
}
