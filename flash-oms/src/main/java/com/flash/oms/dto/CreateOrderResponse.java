package com.flash.oms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 创建订单响应
 */
@Data
@AllArgsConstructor
public class CreateOrderResponse {

    /**
     * 订单号
     */
    private String orderNo;
    /**
     * 提示信息
     */
    private String message;
}
