package com.flash.oms.order.state;

import com.flash.oms.order.context.OrderContext;
import com.flash.oms.order.enums.OrderStatus;

public interface OrderState {

    OrderStatus status();

    void pay(OrderContext context);

    void allocate(OrderContext context);

    void pick(OrderContext context);

    void pack(OrderContext context);

    void waitRider(OrderContext context);

    void deliver(OrderContext context);

    void sign(OrderContext context);

    void cancel(OrderContext context);
}
