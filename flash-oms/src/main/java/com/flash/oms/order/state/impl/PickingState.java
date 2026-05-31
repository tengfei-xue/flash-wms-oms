package com.flash.oms.order.state.impl;

import com.flash.oms.order.context.OrderContext;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

@Component
public class PickingState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.PICKING;
    }

    @Override
    public void pack(OrderContext context) {
        context.advanceTo(OrderStatus.PACKED);
    }

    @Override
    public void cancel(OrderContext context) {
        context.advanceTo(OrderStatus.CANCELLED);
    }
}
