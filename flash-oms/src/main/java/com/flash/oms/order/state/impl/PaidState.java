package com.flash.oms.order.state.impl;

import com.flash.oms.order.context.OrderContext;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

@Component
public class PaidState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.PAID;
    }

    @Override
    public void allocate(OrderContext context) {
        context.advanceTo(OrderStatus.ALLOCATING);
    }

    @Override
    public void cancel(OrderContext context) {
        context.advanceTo(OrderStatus.CANCELLED);
    }
}
