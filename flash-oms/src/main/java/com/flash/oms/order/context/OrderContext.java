package com.flash.oms.order.context;

import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.oms.entity.OmsOrder;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.OrderState;
import com.flash.oms.order.state.OrderStateFactory;
import com.flash.oms.service.OrderStatusLogService;
import lombok.Getter;

@Getter
public class OrderContext {

    private final OmsOrder order;
    private OrderState currentState;
    private final OrderStateFactory stateFactory;
    private final OrderStatusLogService statusLogService;

    public OrderContext(OmsOrder order, OrderStateFactory stateFactory, OrderStatusLogService statusLogService) {
        this.order = order;
        this.stateFactory = stateFactory;
        this.statusLogService = statusLogService;
        this.currentState = stateFactory.getState(order.getStatus());
    }

    public void pay() {
        currentState.pay(this);
    }

    public void allocate() {
        currentState.allocate(this);
    }

    public void pick() {
        currentState.pick(this);
    }

    public void pack() {
        currentState.pack(this);
    }

    public void waitRider() {
        currentState.waitRider(this);
    }

    public void deliver() {
        currentState.deliver(this);
    }

    public void sign() {
        currentState.sign(this);
    }

    public void cancel() {
        currentState.cancel(this);
    }

    public void transitionTo(OrderStatus targetStatus, String eventCode) {
        OrderStatus from = order.getStatus();
        if (from == targetStatus) {
            return;
        }
        order.setStatus(targetStatus);
        currentState = stateFactory.getState(targetStatus);
        if (statusLogService != null) {
            statusLogService.logTransition(order, from, targetStatus, eventCode);
        }
    }

    public void transitionTo(OrderStatus targetStatus) {
        transitionTo(targetStatus, "TRANSITION");
    }

    public void assertStatus(OrderStatus expected) {
        if (order.getStatus() != expected) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR);
        }
    }
}
