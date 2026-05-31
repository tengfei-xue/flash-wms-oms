package com.flash.oms.order.state.impl;

import com.flash.oms.order.context.OrderContext;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

@Component
public class AllocatingState extends AbstractOrderState {

    /**
     * 获取状态
     */
    @Override
    public OrderStatus status() {
        return OrderStatus.ALLOCATING;
    }

    /**
     * 拣货
     */
    @Override
    public void pick(OrderContext context) {
        context.advanceTo(OrderStatus.PICKING);
    }

    @Override
    public void cancel(OrderContext context) {
        context.advanceTo(OrderStatus.CANCELLED);
    }
}
