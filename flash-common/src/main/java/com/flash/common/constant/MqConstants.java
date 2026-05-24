package com.flash.common.constant;

/**
 * 消息队列常量类
 */

public final class MqConstants {

    private MqConstants() {
    }

    /**
     * 订单交换机
     */
    public static final String ORDER_EXCHANGE = "flash.order.topic";
    /**
     * 订单创建队列
     */
    public static final String ORDER_CREATE_QUEUE = "flash.order.create";
    /**
     * 订单创建路由键
     */
    public static final String ORDER_CREATE_ROUTING_KEY = "order.create";
}
