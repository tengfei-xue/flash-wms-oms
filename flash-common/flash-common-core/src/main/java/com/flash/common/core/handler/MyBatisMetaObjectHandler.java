package com.flash.common.core.handler;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import java.lang.reflect.Method;
import java.time.LocalDateTime;

/**
 * 基于 Spring Security {@link SecurityContextHolder} 的全栈审计字段自动填充
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public class MyBatisMetaObjectHandler implements MetaObjectHandler {

    private static final String SYSTEM_OPERATOR = "SYSTEM_STREAM";

    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();
        String operator = resolveOperator();
        strictInsertFill(metaObject, "createTime", LocalDateTime.class, now);
        strictInsertFill(metaObject, "updateTime", LocalDateTime.class, now);
        strictInsertFill(metaObject, "createBy", String.class, operator);
        strictInsertFill(metaObject, "updateBy", String.class, operator);
        strictInsertFill(metaObject, "deleted", Integer.class, 0);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        strictUpdateFill(metaObject, "updateTime", LocalDateTime.class, LocalDateTime.now());
        strictUpdateFill(metaObject, "updateBy", String.class, resolveOperator());
    }

    /**
     * 从 Spring Security {@link SecurityContextHolder} 中获取当前登录用户
     */
    private String resolveOperator() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return SYSTEM_OPERATOR;
        }
        Object principal = authentication.getPrincipal();
        if (principal == null || "anonymousUser".equals(principal)) {
            return SYSTEM_OPERATOR;
        }
        try {
            Class<?> clazz = principal.getClass();

            // 1. 尝试获取 getUsername()
            try {
                // 获取 getUsername 方法
                Method getUsernameMethod = clazz.getMethod("getUsername");
                // 调用 getUsername 方法
                Object usernameObj = getUsernameMethod.invoke(principal);
                // 判断 usernameObj 是否为 String 类型且不为空白
                if (usernameObj instanceof String username && !username.isBlank()) {
                    return username;
                }
            } catch (NoSuchMethodException ignored) {
                // 没有 getUsername 方法则默默跳过
            }

            // 2. 兜底尝试获取 getUserId()
            try {
                Method getUserIdMethod = clazz.getMethod("getUserId");
                Object userIdObj = getUserIdMethod.invoke(principal);
                if (userIdObj != null) {
                    return String.valueOf(userIdObj);
                }
            } catch (NoSuchMethodException ignored) {
                // 没有 getUserId 方法则默默跳过
            }

        } catch (Exception e) {
            // 防御性编程：防止反射调用引发任何未知异常导致正常业务阻断，直接降级为系统流水
            return SYSTEM_OPERATOR;
        }
        return SYSTEM_OPERATOR;
    }
}
