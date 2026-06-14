package com.flash.oms.order.state.impl;

import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.context.OrderContext;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

/**
 *  待支付状态
 */
@Component
public class PendingPaymentState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.PENDING_PAYMENT;
    }

    @Override
    public void pay(OrderContext context) {
        context.advanceTo(OrderStatus.PAID);
    }

    @Override
    public void cancel(OrderContext context) {
        context.advanceTo(OrderStatus.CANCELLED);
    }

    @Override
    public void markWmsExceptional(OrderContext context) {
        context.advanceTo(OrderStatus.WMS_EXCEPTIONAL);
    }

    @Override
    public void beginWmsProcessing(OrderContext context) {
        context.advanceTo(OrderStatus.WMS_PROCESSING);
    }
}
