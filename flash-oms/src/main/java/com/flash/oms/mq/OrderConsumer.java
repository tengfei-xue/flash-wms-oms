package com.flash.oms.mq;

import com.flash.oms.constant.MqConstants;
import com.flash.common.api.dto.mq.OrderMessage;
import com.flash.oms.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * 订单消费者
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderConsumer {

    private final OrderService orderService;

    /**
     * 处理订单创建消息
     */
    @RabbitListener(queues = MqConstants.ORDER_CREATE_QUEUE)
    public void handleCreateOrder(OrderMessage message, Message amqpMessage) {
        log.info("消费订单创建消息: orderNo={}", message.getOrderNo());
        orderService.processOrderMessage(message);
    }
}
