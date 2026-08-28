package com.flash.common.core.security;

import com.flash.common.core.mq.MqPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.lang.reflect.Method;

/**
 * 操作人解析：请求显式 operatorId 优先，否则读 SecurityContext（JWT / MQ 缝合主体）。
 * 无登录上下文时返回 0（系统）。
 */
public final class OperatorSupport {

    private OperatorSupport() {
    }

    /**
     * @param explicit 请求体中的操作人；可为 null
     * @return 最终写入流水的 operatorId，永不返回 null
     */
    public static long resolve(Long explicit) {
        // 1) 请求体中的操作人
        if (explicit != null) {
            return explicit;
        }
        // 获取当前登录用户
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        // 如果当前没有登录用户，则返回0表示为系统操作
        if (authentication == null || authentication.getPrincipal() == null) {
            return 0L;
        }
        Object principal = authentication.getPrincipal();
        // 2) MQ 消费线程缝合的 MqPrincipal
        if (principal instanceof MqPrincipal mqPrincipal) {
            return mqPrincipal.getUserId() != null ? mqPrincipal.getUserId() : 0L;
        }
        // 3) JWT 登录主体（SecurityLoginUser 等带 getUserId 的类型，避免 common 硬依赖 auth-client）
        Long fromGetter = invokeGetUserId(principal);
        return fromGetter != null ? fromGetter : 0L;
    }

    /**
     * @param explicit 请求体中的操作人类型（SYSTEM/USER/RIDER/CS）；可为 null
     * @return 写入流水的 operatorType，默认 SYSTEM
     */
    public static String resolveType(String explicit) {
        if (explicit != null && !explicit.isBlank()) {
            return explicit.trim().toUpperCase();
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getPrincipal() == null) {
            return "SYSTEM";
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof MqPrincipal mqPrincipal) {
            if (mqPrincipal.getRoles() != null
                    && mqPrincipal.getRoles().stream().anyMatch(role -> "SYSTEM".equalsIgnoreCase(role))) {
                return "SYSTEM";
            }
            Long userId = mqPrincipal.getUserId();
            return userId != null && userId > 0 ? "USER" : "SYSTEM";
        }
        Long userId = invokeGetUserId(principal);
        return userId != null && userId > 0 ? "USER" : "SYSTEM";
    }

    private static Long invokeGetUserId(Object principal) {
        try {
            Method method = principal.getClass().getMethod("getUserId");
            Object value = method.invoke(principal);
            if (value instanceof Number number) {
                return number.longValue();
            }
        } catch (ReflectiveOperationException ignored) {
            // 匿名/未知主体：视为系统
        }
        return null;
    }
}
