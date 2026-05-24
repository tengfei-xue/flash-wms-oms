package com.flash.oms.order.state;

import com.flash.common.exception.BusinessException;
import com.flash.common.result.ResultCode;
import com.flash.oms.order.context.OrderContext;
import com.flash.oms.order.enums.OrderStatus;

public abstract class AbstractOrderState implements OrderState {

    protected void reject(String action) {
        throw new BusinessException(ResultCode.ORDER_STATUS_ERROR.getCode(),
                "当前状态 [" + status() + "] 不允许执行: " + action);
    }

    @Override
    public void pay(OrderContext context) {
        reject("pay");
    }

    @Override
    public void allocate(OrderContext context) {
        reject("allocate");
    }

    @Override
    public void pick(OrderContext context) {
        reject("pick");
    }

    @Override
    public void pack(OrderContext context) {
        reject("pack");
    }

    @Override
    public void waitRider(OrderContext context) {
        reject("waitRider");
    }

    @Override
    public void deliver(OrderContext context) {
        reject("deliver");
    }

    @Override
    public void sign(OrderContext context) {
        reject("sign");
    }

    @Override
    public void cancel(OrderContext context) {
        reject("cancel");
    }
}
