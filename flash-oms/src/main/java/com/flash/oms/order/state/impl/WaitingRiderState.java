package com.flash.oms.order.state.impl;

import com.flash.oms.order.context.OrderContext;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

@Component
public class WaitingRiderState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.WAITING_RIDER;
    }

    @Override
    public void deliver(OrderContext context) {
        context.advanceTo(OrderStatus.DELIVERING);
    }

    @Override
    public void cancel(OrderContext context) {
        context.advanceTo(OrderStatus.CANCELLED);
    }
}
