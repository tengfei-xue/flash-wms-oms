package com.flash.oms.constant;

/**
 * OMS 消息队列常量
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public final class MqConstants {

    public static final String ORDER_EXCHANGE = "flash.order.topic";
    public static final String ORDER_CREATE_QUEUE = "flash.order.create";
    public static final String ORDER_CREATE_ROUTING_KEY = "order.create";

    private MqConstants() {
    }
}
