package com.flash.oms.order.state.impl;

import com.flash.oms.order.context.OrderContext;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

/**
 * WMS 预占异常态：禁止一切常规动作（含 cancel），仅 MQ/运维二次预占治愈链路可推进。
 */
@Component
public class WmsExceptionalState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.WMS_EXCEPTIONAL;
    }

    @Override
    public void recoverWmsReserve(OrderContext context) {
        context.advanceTo(OrderStatus.PENDING_PAYMENT);
    }

    @Override
    public void beginWmsProcessing(OrderContext context) {
        context.advanceTo(OrderStatus.WMS_PROCESSING);
    }
}

