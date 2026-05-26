package com.flash.oms.order.state.impl;

import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.context.OrderContext;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

/**
 * ?????
 */
@Component
public class PendingPaymentState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.PENDING_PAYMENT;
    }

    @Override
    public void pay(OrderContext context) {
        context.transitionTo(OrderStatus.PAID, "PAY");
    }

    @Override
    public void cancel(OrderContext context) {
        context.transitionTo(OrderStatus.CANCELLED, "CANCEL");
    }
}
