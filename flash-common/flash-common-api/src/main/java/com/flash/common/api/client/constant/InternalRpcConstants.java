package com.flash.common.api.client.constant;

/**
 * 微服务内网 RPC 契约常量
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public final class InternalRpcConstants {

    // 微服务内网 RPC 调用密钥（OMS/WMS/网关 → Auth，禁止暴露公网）的请求头KEY
    public static final String HEADER_INTERNAL_RPC_SECRET = "X-Flash-Internal-Secret";

    private InternalRpcConstants() {
    }
}
