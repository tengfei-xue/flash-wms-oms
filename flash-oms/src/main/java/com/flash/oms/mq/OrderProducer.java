package com.flash.oms.mq;

import com.flash.common.api.dto.mq.OrderMessage;
import com.flash.oms.constant.MqConstants;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * 订单生产者：审计身份由 {@code MqAuditProducerPostProcessor} 全局缝合进消息头。
 */
@Component
@RequiredArgsConstructor
public class OrderProducer {

    private final RabbitTemplate rabbitTemplate;

    public void sendCreateOrderMessage(OrderMessage message) {
        rabbitTemplate.convertAndSend(
                MqConstants.ORDER_EXCHANGE,
                MqConstants.ORDER_CREATE_ROUTING_KEY,
                message);
    }
}
