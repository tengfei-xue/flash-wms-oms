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

    /**
     * WMS 预占结果未知，进入 WMS 异常态（仅 PENDING_PAYMENT 可触发）
     */
    void markWmsExceptional(OrderContext context);

    /**
     * WMS 二次预占成功，恢复待支付（仅 WMS_EXCEPTIONAL 可触发）
     */
    void recoverWmsReserve(OrderContext context);

    /**
     * 进入 WMS 预占占坑态（PENDING_PAYMENT / WMS_EXCEPTIONAL → WMS_PROCESSING）
     */
    void beginWmsProcessing(OrderContext context);

    /**
     * WMS 预占 RPC 成功，恢复待支付（仅 WMS_PROCESSING 可触发）
     */
    void completeOrphanReserve(OrderContext context);

    /**
     * WMS 出库 confirm 结果未知，进入出库异常态
     */
    void markDeliverExceptional(OrderContext context);

    /**
     * 进入出库 confirm 占坑态（WAITING_RIDER / DELIVER_EXCEPTIONAL → DELIVER_PROCESSING）
     */
    void beginDeliverProcessing(OrderContext context);

    /**
     * WMS 出库 confirm RPC 成功，进入配送中（仅 DELIVER_PROCESSING 可触发）
     */
    void completeDeliver(OrderContext context);

    /**
     * WMS 出库 confirm 幂等成功，恢复配送中（仅 DELIVER_EXCEPTIONAL 可触发）
     */
    void recoverDeliverConfirm(OrderContext context);
}
