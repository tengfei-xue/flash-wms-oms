package com.flash.oms.order.state.impl;

import com.flash.oms.order.context.OrderContext;
import com.flash.oms.order.enums.OrderStatus;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

@Component
public class CancelledState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.CANCELLED;
    }
}
