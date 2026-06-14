package com.flash.oms.enums;

/**
 * 订单状态（与 oms_order.order_status 字段一致）
 */
public enum OrderStatus {

    /**
     * 待支付
     */
    PENDING_PAYMENT,
    /**
     *  已支付
     */
    PAID,
    /**
     *  分配仓库
     */
    ALLOCATING,
    /**
     *  拣货中
     */
    PICKING,
    /**
     *  已打包
     */
    PACKED,
    /**
     *  等待骑手
     */
    WAITING_RIDER,
    /**
     *  配送中
     */
    DELIVERING,
    /**
     *  已签收
     */
    SIGNED,
    /**
     *  已取消
     */
    CANCELLED,
    /**
     * WMS 预占进行中（短事务占坑，RPC 在锁外执行）
     */
    WMS_PROCESSING,
    /**
     * WMS 预占异常（网络超时/未知异常），等待重试或人工处理
     */
    WMS_EXCEPTIONAL,
    /**
     * WMS 出库 confirm 进行中（短事务占坑，RPC 在锁外执行）
     */
    DELIVER_PROCESSING,
    /**
     * WMS 出库确认异常（confirm 超时/未知），等待幂等重试 deliver
     */
    DELIVER_EXCEPTIONAL
}
