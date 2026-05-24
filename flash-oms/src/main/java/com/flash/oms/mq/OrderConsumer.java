package com.flash.oms.mq;

import com.flash.common.constant.MqConstants;
import com.flash.oms.dto.OrderMessage;
import com.flash.oms.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderConsumer {

    private final OrderService orderService;

    @RabbitListener(queues = MqConstants.ORDER_CREATE_QUEUE)
    public void handleCreateOrder(OrderMessage message) {
        log.info("消费订单创建消息: orderNo={}", message.getOrderNo());
        orderService.processOrderMessage(message);
    }
}
