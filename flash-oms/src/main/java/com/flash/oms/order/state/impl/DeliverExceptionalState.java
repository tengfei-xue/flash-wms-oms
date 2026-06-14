package com.flash.oms.order.state.impl;

import com.flash.oms.order.context.OrderContext;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.AbstractOrderState;
import org.springframework.stereotype.Component;

/**
 * 出库确认异常态：禁止常规推进，仅允许专用 deliver 幂等重试链路治愈。
 */
@Component
public class DeliverExceptionalState extends AbstractOrderState {

    @Override
    public OrderStatus status() {
        return OrderStatus.DELIVER_EXCEPTIONAL;
    }

    @Override
    public void recoverDeliverConfirm(OrderContext context) {
        context.advanceTo(OrderStatus.DELIVERING);
    }

    @Override
    public void beginDeliverProcessing(OrderContext context) {
        context.advanceTo(OrderStatus.DELIVER_PROCESSING);
    }
}
