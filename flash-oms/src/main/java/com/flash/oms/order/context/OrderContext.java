package com.flash.oms.order.context;

import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.oms.entity.OmsOrder;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.state.OrderState;
import com.flash.oms.order.state.OrderStateFactory;
import lombok.Getter;

/**
 * 订单状态上下文：仅负责内存态校验与状态推进，不在此处写状态日志。
 * 状态日志必须在数据库乐观锁更新成功后，由上层服务统一落库，避免“日志已写但订单未变”的脏数据。
 */
@Getter
public class OrderContext {

    private final OmsOrder order;
    private OrderState currentState;
    private final OrderStateFactory stateFactory;

    public OrderContext(OmsOrder order, OrderStateFactory stateFactory) {
        this.order = order;
        this.stateFactory = stateFactory;
        this.currentState = stateFactory.getState(order.getStatus());
    }

    /**
     * 前置断言：当前状态必须等于期望值，否则拒绝推进（防越级/并发穿透）。
     */
    public void requireStatus(OrderStatus expected) {
        if (order.getStatus() != expected) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR.getCode(),
                    "订单状态不匹配，期望=" + expected + "，实际=" + order.getStatus());
        }
    }

    public void pay() {
        requireStatus(OrderStatus.PENDING_PAYMENT);
        currentState.pay(this);
    }

    public void allocate() {
        requireStatus(OrderStatus.PAID);
        currentState.allocate(this);
    }

    public void pick() {
        requireStatus(OrderStatus.ALLOCATING);
        currentState.pick(this);
    }

    public void pack() {
        requireStatus(OrderStatus.PICKING);
        currentState.pack(this);
    }

    public void waitRider() {
        requireStatus(OrderStatus.PACKED);
        currentState.waitRider(this);
    }

    public void deliver() {
        requireStatus(OrderStatus.WAITING_RIDER);
        currentState.deliver(this);
    }

    public void sign() {
        requireStatus(OrderStatus.DELIVERING);
        currentState.sign(this);
    }

    public void cancel() {
        currentState.cancel(this);
    }

    /**
     * 标记 WMS 异常
     */
    public void markWmsExceptional() {
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT
                && order.getStatus() != OrderStatus.WMS_PROCESSING) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR.getCode(),
                    "订单状态不匹配，无法标记 WMS 异常: " + order.getStatus());
        }
        currentState.markWmsExceptional(this);
    }

    public void recoverWmsReserve() {
        requireStatus(OrderStatus.WMS_EXCEPTIONAL);
        currentState.recoverWmsReserve(this);
    }

    public void beginWmsProcessing() {
        currentState.beginWmsProcessing(this);
    }

    public void completeOrphanReserve() {
        requireStatus(OrderStatus.WMS_PROCESSING);
        currentState.completeOrphanReserve(this);
    }

    public void markDeliverExceptional() {
        if (order.getStatus() == OrderStatus.WAITING_RIDER) {
            currentState.markDeliverExceptional(this);
            return;
        }
        requireStatus(OrderStatus.DELIVER_PROCESSING);
        currentState.markDeliverExceptional(this);
    }

    public void beginDeliverProcessing() {
        currentState.beginDeliverProcessing(this);
    }

    public void completeDeliver() {
        requireStatus(OrderStatus.DELIVER_PROCESSING);
        currentState.completeDeliver(this);
    }

    public void recoverDeliverConfirm() {
        requireStatus(OrderStatus.DELIVER_EXCEPTIONAL);
        currentState.recoverDeliverConfirm(this);
    }

    /**
     * 仅推进内存状态，不写日志。返回推进前状态，供上层在 DB 更新成功后写日志。
     */
    public OrderStatus advanceTo(OrderStatus targetStatus) {
        OrderStatus from = order.getStatus();
        if (from == targetStatus) {
            return from;
        }
        order.setStatus(targetStatus);
        currentState = stateFactory.getState(targetStatus);
        return from;
    }
}
