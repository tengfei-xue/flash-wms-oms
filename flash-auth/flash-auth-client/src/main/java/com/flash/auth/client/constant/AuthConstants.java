package com.flash.auth.client.constant;

/**
 * 认证与 MQ 审计透传常量
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public final class AuthConstants {

    public static final String BEARER_PREFIX = "Bearer ";
    public static final String HEADER_AUTHORIZATION = "Authorization";
    /**
     * 网关剥离 Authorization 后，向认证中心透传的原始 JWT（仅内网使用）。
     * 用于注销写入黑名单，以及 auth-server 侧黑名单校验。
     */
    public static final String HEADER_ACCESS_TOKEN = "X-Flash-Access-Token";
    /** Redis 注销黑名单 key 前缀（Gateway / Auth 共用） */
    public static final String TOKEN_BLACKLIST_KEY_PREFIX = "auth:blacklist:";
    /** 网关验签后向下游透传的真实用户 ID（明文，全网只做一次 JWT 解密） */
    public static final String HEADER_USER_ID = "X-User-Id";
    /** 网关验签后向下游透传的真实角色列表（明文，多角色逗号分隔） */
    public static final String HEADER_USER_ROLE = "X-User-Role";
    /** 网关验签后向下游透传的用户名（JWT subject） */
    public static final String HEADER_USER_NAME = "X-User-Name";
    /** 网关验签后向下游透传的权限列表（明文，逗号分隔） */
    public static final String HEADER_USER_PERM = "X-User-Perm";
    /** Servlet 请求属性：内网 RPC 哨兵已完成密钥验真，禁止 JWT 过滤器二次覆盖 */
    public static final String ATTR_INTERNAL_RPC_AUTHENTICATED = "flash.internal.rpc.authenticated";
    /** 内网 Feign 调用注入的系统级角色标识 */
    public static final String ROLE_INTERNAL_RPC = "INTERNAL_RPC";
    public static final String CLAIM_USER_ID = "uid";
    public static final String CLAIM_ROLES = "roles";
    public static final String CLAIM_PERMISSIONS = "perms";
    /** 微服务内网 RPC 调用密钥（OMS/WMS/网关 → Auth，禁止暴露公网）的请求头KEY */
    public static final String HEADER_INTERNAL_RPC_SECRET = "X-Flash-Internal-Secret";
    public static final long SYSTEM_OPERATOR_ID = 0L;

    private AuthConstants() {
    }
}
