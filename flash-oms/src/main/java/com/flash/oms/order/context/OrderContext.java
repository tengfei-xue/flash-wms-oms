package com.flash.oms.order.context;

import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.oms.order.domain.Order;
import com.flash.oms.order.enums.OrderStatus;
import com.flash.oms.order.state.OrderState;
import com.flash.oms.order.state.OrderStateFactory;
import lombok.Getter;

@Getter
public class OrderContext {

    private final Order order;
    private OrderState currentState;

    public OrderContext(Order order, OrderStateFactory stateFactory) {
        this.order = order;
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

    public void transitionTo(OrderStatus targetStatus) {
        if (order.getStatus() == targetStatus) {
            return;
        }
        order.setStatus(targetStatus);
        currentState = OrderStateFactory.getStateBean(targetStatus);
    }

    public void assertStatus(OrderStatus expected) {
        if (order.getStatus() != expected) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR);
        }
    }
}
