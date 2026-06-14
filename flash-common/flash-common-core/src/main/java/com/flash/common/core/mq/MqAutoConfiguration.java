package com.flash.common.core.mq;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

/**
 * MQ 分布式审计身份缝合自动装配（可选生效，不污染未引入 AMQP 的服务）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@AutoConfiguration // 标识这是一个自动配置类,Spring Boot启动时自动加载这个配置类
@ConditionalOnClass({RabbitTemplate.class, org.springframework.amqp.rabbit.annotation.RabbitListener.class}) // 只有当项目中引入了RabbitMQ（AMQP）时才生效
@ConditionalOnProperty(prefix = "flash.mq.audit", name = "enabled", havingValue = "true", matchIfMissing = true) // 根据配置文件中的 flash.mq.audit.enabled 属性决定是否生效，默认为 true
@EnableConfigurationProperties(MqProperties.class) // 启用配置属性
@EnableAspectJAutoProxy // 开启AOP代理
public class MqAutoConfiguration {

    /**
     * 将MQ生产者后置处理器 注册进Spring容器
     * 作用：在发送MQ消息时，自动把当前用户信息写入消息头。
     */
    @Bean
    public MqProducerPostProcessor mqAuditProducerPostProcessor() {
        return new MqProducerPostProcessor();
    }

    /**
     * 将MQ消费者切面注册进Spring容器
     * 作用： 在消费MQ消息时，从消息头中取出用户信息，恢复到当前线程
     */
    @Bean
    public MqConsumerAspect mqAuditConsumerAspect() {
        return new MqConsumerAspect();
    }

    /**
     * 把所有 RabbitTemplate 挂上生产者 PostProcessor，业务代码不用每次 convertAndSend 手写 Header
     *  作用： 给所有 RabbitTemplate 添加消息前置处理器
     * @param postProcessor 生产者后置处理器
     * @return BeanPostProcessor
     */
    //BeanPostProcessor 的作用：
    //Spring 容器初始化每个 Bean 后都会调用这个处理器
    //如果是 RabbitTemplate，就自动给它挂载上审计处理器
    //业务代码完全不用关心这个功能
    @Bean
    public BeanPostProcessor rabbitTemplateMqAuditRegistrar(MqProducerPostProcessor postProcessor) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
                if (bean instanceof RabbitTemplate rabbitTemplate) {
                    rabbitTemplate.addBeforePublishPostProcessors(postProcessor);
                }
                return bean;
            }
        };
    }
}
