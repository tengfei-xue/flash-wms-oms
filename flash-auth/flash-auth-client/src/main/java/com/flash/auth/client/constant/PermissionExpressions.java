package com.flash.auth.client.constant;

/**
 * {@code @PreAuthorize} SpEL 表达式复用：内网 RPC（服务间 Feign）须与用户权限并存，避免阻断 OMS→WMS 等链路。
 */
public final class PermissionExpressions {

    public static final String INTERNAL_RPC = "hasRole('INTERNAL_RPC')";

    public static final String WMS_INVENTORY_READ =
            INTERNAL_RPC + " or hasAuthority('" + PermissionCodes.WMS_INVENTORY_READ + "')";

    public static final String WMS_INVENTORY_WRITE =
            INTERNAL_RPC + " or hasAuthority('" + PermissionCodes.WMS_INVENTORY_WRITE + "')";

    public static final String MDM_READ =
            INTERNAL_RPC + " or hasAuthority('" + PermissionCodes.MDM_READ + "')";

    public static final String OMS_ORDER_READ =
            INTERNAL_RPC + " or hasAuthority('" + PermissionCodes.OMS_ORDER_READ + "')";

    public static final String OMS_ORDER_WRITE =
            INTERNAL_RPC + " or hasAuthority('" + PermissionCodes.OMS_ORDER_WRITE + "')";

    private PermissionExpressions() {
    }
}
