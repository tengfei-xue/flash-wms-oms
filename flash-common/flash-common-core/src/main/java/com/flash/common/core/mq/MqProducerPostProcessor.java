package com.flash.common.core.mq;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;

/**
 * RabbitMQ 生产者消息后处理器：发送前将当前 SecurityContext 操作人缝合进 Message Header
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public class MqProducerPostProcessor implements MessagePostProcessor {

    @Override
    public Message postProcessMessage(Message message) {
        // 将当前 SecurityContext 操作人信息缝合进 Message Header
        MqContextBridge.captureCurrentOperator().ifPresent(snapshot -> {
            String encoded = MqUserCodec.encode(snapshot);
            if (encoded != null && !encoded.isBlank()) {
                message.getMessageProperties().setHeader(MqConstants.HEADER_AUDIT_USER, encoded);
            }
        });
        return message;
    }
}
