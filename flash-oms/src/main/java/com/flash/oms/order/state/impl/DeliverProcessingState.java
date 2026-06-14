package com.flash.oms.order.state.impl;

import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.context.OrderContext;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

/**
 * WMS 出库 confirm 进行中：占坑中间态，RPC 在锁外执行。
 */
@Component
public class DeliverProcessingState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.DELIVER_PROCESSING;
    }

    @Override
    public void markDeliverExceptional(OrderContext context) {
        context.advanceTo(OrderStatus.DELIVER_EXCEPTIONAL);
    }

    @Override
    public void completeDeliver(OrderContext context) {
        context.advanceTo(OrderStatus.DELIVERING);
    }
}
