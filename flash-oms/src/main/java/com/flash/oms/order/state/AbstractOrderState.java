package com.flash.oms.order.state;

import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.context.OrderContext;

/**
 * 订单状态抽象类
 */
public abstract class AbstractOrderState implements OrderState {

    /**
     * 拒绝操作
     */
    protected void reject(String action) {
        throw new BusinessException(ResultCode.ORDER_STATUS_ERROR.getCode(),
                " 订单状态 [" + status() + "] 不允许： " + action);
    }

    /**
     * 支付
     */
    @Override
    public void pay(OrderContext context) {
        reject("pay");
    }

    /**
     * 分配仓库
     */
    @Override
    public void allocate(OrderContext context) {
        reject("allocate");
    }

    /**
     * 拣货
     */
    @Override
    public void pick(OrderContext context) {
        reject("pick");
    }

    /**
     * 打包
     */
    @Override
    public void pack(OrderContext context) {
        reject("pack");
    }

    /**
     * 等待骑手
     */
    @Override
    public void waitRider(OrderContext context) {
        reject("waitRider");
    }

    /**
     * 配送
     */
    @Override
    public void deliver(OrderContext context) {
        reject("deliver");
    }

    /**
     * 签收
     */
    @Override
    public void sign(OrderContext context) {
        reject("sign");
    }

    /**
     * 取消
     */
    @Override
    public void cancel(OrderContext context) {
        reject("cancel");
    }

    /**
     * WMS 预占结果未知，进入 WMS 异常态
     */
    @Override
    public void markWmsExceptional(OrderContext context) {
        reject("markWmsExceptional");
    }

    /**
     * WMS 二次预占成功，恢复待支付
     */
    @Override
    public void recoverWmsReserve(OrderContext context) {
        reject("recoverWmsReserve");
    }

    @Override
    public void beginWmsProcessing(OrderContext context) {
        reject("beginWmsProcessing");
    }

    @Override
    public void completeOrphanReserve(OrderContext context) {
        reject("completeOrphanReserve");
    }

    @Override
    public void markDeliverExceptional(OrderContext context) {
        reject("markDeliverExceptional");
    }

    @Override
    public void beginDeliverProcessing(OrderContext context) {
        reject("beginDeliverProcessing");
    }

    @Override
    public void completeDeliver(OrderContext context) {
        reject("completeDeliver");
    }

    @Override
    public void recoverDeliverConfirm(OrderContext context) {
        reject("recoverDeliverConfirm");
    }
}
