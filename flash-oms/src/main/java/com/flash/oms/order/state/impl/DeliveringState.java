package com.flash.oms.order.state.impl;

import com.flash.oms.order.context.OrderContext;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

@Component
public class DeliveringState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.DELIVERING;
    }

    @Override
    public void sign(OrderContext context) {
        context.transitionTo(OrderStatus.SIGNED, "SIGN");
    }
}
