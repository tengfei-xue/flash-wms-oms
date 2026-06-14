package com.flash.common.core.mq;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.amqp.core.Message;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * RabbitMQ 消费者 AOP 切面：从 Message Header 逆向缝合 SecurityContext，并在 finally 中防御线程脏复用
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Slf4j
@Aspect
@Order(Ordered.HIGHEST_PRECEDENCE) // 最高优先级，确保在其他切面之前执行
public class MqConsumerAspect {

    /**
     * 环绕通知：从 Message Header 逆向缝合 SecurityContext，并在 finally 中防御线程脏复用
     *
     * @param joinPoint 切点
     * @return 结果
     */
    @Around("@annotation(org.springframework.amqp.rabbit.annotation.RabbitListener)") // 环绕有注解的 RabbitListener 方法
    public Object stitchSecurityContextAroundListener(ProceedingJoinPoint joinPoint) throws Throwable {
        try {
            // 从方法参数中解析出 MqUserSnapshot
            resolveSnapshot(joinPoint.getArgs()).ifPresentOrElse(
                    this::bindSecurityContext,
                    () -> log.debug("MQ 消息未携带审计操作人，消费线程将使用 MyBatis 默认兜底值"));
            return joinPoint.proceed();
        } finally {
            // 当前mq消息处理完毕，清空SecurityContext
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 从方法参数中解析出 MqUserSnapshot
     */
    private Optional<MqUserSnapshot> resolveSnapshot(Object[] args) {
        for (Object arg : args) {
            if (!(arg instanceof Message message)) {
                continue;
            }
            Object auditHeader = message.getMessageProperties().getHeaders().get(MqConstants.HEADER_AUDIT_USER);
            if (auditHeader != null) {
                // 尝试从 Message Header 中解析 MqUserSnapshot
                Optional<MqUserSnapshot> decoded = MqUserCodec.decode(String.valueOf(auditHeader));
                // 如果解析成功，则返回
                if (decoded.isPresent()) {
                    return decoded;
                }
            }
            // 尝试从 Message Header 中解析 Legacy Operator User ID
            Object legacyUserId = message.getMessageProperties().getHeaders()
                    .get(MqConstants.LEGACY_HEADER_OPERATOR_USER_ID);
            if (legacyUserId != null) {
                Long userId = parseUserId(legacyUserId);
                return Optional.of(new MqUserSnapshot(
                        userId,
                        "mq-operator-" + userId,
                        List.of("SYSTEM")));
            }
        }
        return Optional.empty();
    }

    /**
     * 将 MqUserSnapshot 绑定到 SecurityContext
     */
    private void bindSecurityContext(MqUserSnapshot snapshot) {
        MqPrincipal principal = new MqPrincipal(
                snapshot.getUserId(),
                snapshot.getUsername(),
                snapshot.getRoles());
        // 将角色列表转换为 SimpleGrantedAuthority 列表
        List<SimpleGrantedAuthority> authorities = principal.getRoles().stream()
                .map(role -> new SimpleGrantedAuthority(role.startsWith("ROLE_") ? role : "ROLE_" + role))
                .collect(Collectors.toList());
        // 创建 UsernamePasswordAuthenticationToken 并设置到 SecurityContext
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    /**
     * 解析用户 ID
     */
    private Long parseUserId(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
