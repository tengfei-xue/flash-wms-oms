package com.flash.oms.order.state.impl;

import com.flash.oms.order.context.OrderContext;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

@Component
public class PackedState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.PACKED;
    }

    @Override
    public void waitRider(OrderContext context) {
        context.advanceTo(OrderStatus.WAITING_RIDER);
    }

    @Override
    public void cancel(OrderContext context) {
        context.advanceTo(OrderStatus.CANCELLED);
    }
}
