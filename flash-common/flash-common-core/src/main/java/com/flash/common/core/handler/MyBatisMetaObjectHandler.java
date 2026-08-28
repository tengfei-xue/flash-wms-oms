package com.flash.common.core.handler;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.flash.common.core.security.OperatorSupport;
import org.apache.ibatis.reflection.MetaObject;

import java.time.LocalDateTime;

/**
 * 基于 Spring Security {@link org.springframework.security.core.context.SecurityContextHolder} 的全栈审计字段自动填充。
 * create_by / update_by 与库表 BIGINT 对齐，写入操作人 userId（无登录上下文时为 0）。
 */
public class MyBatisMetaObjectHandler implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();
        Long operatorId = resolveOperatorId();
        strictInsertFill(metaObject, "createTime", LocalDateTime.class, now);
        strictInsertFill(metaObject, "updateTime", LocalDateTime.class, now);
        strictInsertFill(metaObject, "createBy", Long.class, operatorId);
        strictInsertFill(metaObject, "updateBy", Long.class, operatorId);
        strictInsertFill(metaObject, "deleted", Integer.class, 0);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        strictUpdateFill(metaObject, "updateTime", LocalDateTime.class, LocalDateTime.now());
        strictUpdateFill(metaObject, "updateBy", Long.class, resolveOperatorId());
    }

    private static Long resolveOperatorId() {
        long operatorId = OperatorSupport.resolve(null);
        return operatorId > 0 ? operatorId : 0L;
    }
}
