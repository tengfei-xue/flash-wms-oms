package com.flash.common.api.dto.order;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 订单详情 RPC 响应
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderDetailResponse implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 订单号 */
    private String orderNo;

    /** 下单用户 ID */
    private Long userId;

    /** 订单状态码（与 OMS order_status 枚举 ordinal 对齐） */
    private Integer status;

    /** 订单总价（单位：元，取整） */
    private Long totalPrice;
}
