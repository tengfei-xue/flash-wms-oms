package com.flash.oms.order.state.impl;

import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.context.OrderContext;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

/**
 * WMS 预占进行中：占坑中间态，禁止常规动作，RPC 在锁外执行。
 */
@Component
public class WmsProcessingState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.WMS_PROCESSING;
    }

    @Override
    public void cancel(OrderContext context) {
        context.advanceTo(OrderStatus.CANCELLED);
    }

    @Override
    public void markWmsExceptional(OrderContext context) {
        context.advanceTo(OrderStatus.WMS_EXCEPTIONAL);
    }

    @Override
    public void completeOrphanReserve(OrderContext context) {
        context.advanceTo(OrderStatus.PENDING_PAYMENT);
    }
}
