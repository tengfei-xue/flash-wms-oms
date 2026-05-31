package com.flash.oms.config;

import com.flash.common.constant.MqConstants;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMq配置类
 */
@Configuration
public class RabbitMqConfig {
    /**
     * 订单交换机
     */
    @Bean
    public TopicExchange orderExchange() {
        // 参数1：交换机名称
        // 参数2：true = 持久化（重启不丢失）
        // 参数3：false = 不自动删除
        return new TopicExchange(MqConstants.ORDER_EXCHANGE, true, false);
    }

    /**
     * 订单创建队列
     */
    @Bean
    public Queue orderCreateQueue() {
        // 参数1：队列名称
        // 参数2：true = 持久化（重启不丢失）
        return new Queue(MqConstants.ORDER_CREATE_QUEUE, true);
    }

    /**
     * 订单创建队列绑定
     */
    @Bean
    public Binding orderCreateBinding(Queue orderCreateQueue, TopicExchange orderExchange) {
        // 参数1：队列
        // 参数2：交换机
        // 参数3：路由键
        return BindingBuilder.bind(orderCreateQueue)
                .to(orderExchange)
                .with(MqConstants.ORDER_CREATE_ROUTING_KEY);
    }
}
