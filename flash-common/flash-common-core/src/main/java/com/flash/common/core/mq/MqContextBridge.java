package com.flash.common.core.mq;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * 从 Spring Security {@code SecurityContextHolder} 反射提取操作人快照，避免强绑定具体 Principal 类型
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public final class MqContextBridge {

    private MqContextBridge() {
    }

    /**
     * 从 Spring Security 安全上下文中提取当前操作人信息
     * @return 消息头中透传的操作人快照，这里使用 {@link Optional} 包装是为了避免空指针异常
     */
    public static Optional<MqUserSnapshot> captureCurrentOperator() {
        if (!isSecurityContextAvailable()) {
            return Optional.empty();
        }
        try {
            // 通过反射获取 Spring Security 安全上下文
            Class<?> holderClass = Class.forName("org.springframework.security.core.context.SecurityContextHolder");
            // 获取安全上下文中的内容
            Object context = holderClass.getMethod("getContext").invoke(null);
            // 获取认证信息
            Object authentication = context.getClass().getMethod("getAuthentication").invoke(context);
            if (authentication == null) {
                return Optional.empty();
            }
            Boolean authenticated = (Boolean) authentication.getClass().getMethod("isAuthenticated").invoke(authentication);
            if (authenticated == null || !authenticated) {
                return Optional.empty();
            }
            Object principal = authentication.getClass().getMethod("getPrincipal").invoke(authentication);
            if (principal == null || "anonymousUser".equals(principal)) {
                return Optional.empty();
            }
            // 提取操作人快照
            MqUserSnapshot snapshot = extractSnapshot(principal);
            if (snapshot == null) {
                return Optional.empty();
            }
            return Optional.of(snapshot);
        } catch (ReflectiveOperationException | ClassCastException | NoClassDefFoundError e) {
            return Optional.empty();
        }
    }

    /**
     * 判断 Spring Security 安全上下文是否存在
     */
    private static boolean isSecurityContextAvailable() {
        try {
            Class.forName("org.springframework.security.core.context.SecurityContextHolder");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /**
     * 从 Principal 中提取操作人快照
     */
    private static MqUserSnapshot extractSnapshot(Object principal) {
        Long userId = invokeLong(principal, "getUserId");
        String username = invokeString(principal, "getUsername");
        List<String> roles = invokeRoles(principal);
        if ((userId == null || userId <= 0L) && (username == null || username.isBlank())) {
            return null;
        }
        return new MqUserSnapshot(userId, username, roles);
    }

    /**
     * 调用对象的 getter 方法获取 Long 类型值
     */
    private static Long invokeLong(Object target, String methodName) {
        try {
            Method method = target.getClass().getMethod(methodName);
            Object value = method.invoke(target);
            if (value instanceof Number number) {
                return number.longValue();
            }
        } catch (ReflectiveOperationException ignored) {
            // 非标准 Principal，跳过
        }
        return null;
    }

    /**
     * 调用对象的 getter 方法获取 String 类型值
     */
    private static String invokeString(Object target, String methodName) {
        try {
            Method method = target.getClass().getMethod(methodName);
            Object value = method.invoke(target);
            if (value instanceof String str) {
                return str;
            }
        } catch (ReflectiveOperationException ignored) {
            // 非标准 Principal，跳过
        }
        return null;
    }

    /**
     * 调用对象的 getter 方法获取角色列表
     */
    @SuppressWarnings("unchecked")
    private static List<String> invokeRoles(Object target) {
        try {
            Method method = target.getClass().getMethod("getRoles");
            Object value = method.invoke(target);
            if (value instanceof List<?> list) {
                List<String> roles = new ArrayList<>();
                for (Object item : list) {
                    if (item != null) {
                        roles.add(item.toString());
                    }
                }
                return roles;
            }
            if (value instanceof Collection<?> collection) {
                List<String> roles = new ArrayList<>();
                for (Object item : collection) {
                    if (item != null) {
                        roles.add(item.toString());
                    }
                }
                return roles;
            }
        } catch (ReflectiveOperationException ignored) {
            // 非标准 Principal，跳过
        }
        return Collections.emptyList();
    }
}
