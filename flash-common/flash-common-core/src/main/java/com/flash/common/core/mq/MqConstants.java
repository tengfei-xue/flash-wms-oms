package com.flash.common.core.mq;

/**
 * 分布式 MQ 审计身份透传常量
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public final class MqConstants {

    /** 消息头：序列化后的操作人快照（JSON） */
    public static final String HEADER_AUDIT_USER = "X-Flash-Audit-User";

    /** 兼容历史 OMS 仅透传 userId 的请求头 */
    public static final String LEGACY_HEADER_OPERATOR_USER_ID = "X-Flash-Operator-User-Id";

    public static final String SYSTEM_OPERATOR_USERNAME = "SYSTEM_STREAM";

    private MqConstants() {
    }
}
