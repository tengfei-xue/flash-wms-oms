package com.flash.oms.mq;

import com.flash.common.constant.MqConstants;
import com.flash.oms.dto.OrderMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * 订单生产者
 */
@Component
@RequiredArgsConstructor
public class OrderProducer {

    private final RabbitTemplate rabbitTemplate;

    /**
     * 生产者发送创建订单消息
     */
    public void sendCreateOrderMessage(OrderMessage message) {
        rabbitTemplate.convertAndSend(
                MqConstants.ORDER_EXCHANGE,
                MqConstants.ORDER_CREATE_ROUTING_KEY,
                message);
    }
}
