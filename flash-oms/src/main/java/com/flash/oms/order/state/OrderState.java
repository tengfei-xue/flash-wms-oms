package com.flash.oms.order.state;

import com.flash.oms.enums.OrderStatus;
import com.flash.oms.order.context.OrderContext;

/**
 *  订单状态接口
 */
public interface OrderState {

    /**
     * 获取订单状态
     */
    OrderStatus status();

    /**
     * 支付
     */
    void pay(OrderContext context);

    /**
     * 分配仓库
     */
    void allocate(OrderContext context);

    /**
     * 拣货
     */
    void pick(OrderContext context);

    /**
     * 打包
     */
    void pack(OrderContext context);

    /**
     * 等待骑手
     */
    void waitRider(OrderContext context);

    /**
     * 配送
     */
    void deliver(OrderContext context);

    /**
     * 签收
     */
    void sign(OrderContext context);

    /**
     * 取消
     */
    void cancel(OrderContext context);
}
