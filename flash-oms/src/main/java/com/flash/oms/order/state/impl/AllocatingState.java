package com.flash.oms.order.state.impl;

import com.flash.oms.order.context.OrderContext;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

@Component
public class AllocatingState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.ALLOCATING;
    }

    @Override
    public void pick(OrderContext context) {
        context.transitionTo(OrderStatus.PICKING, "PICK");
    }
}
