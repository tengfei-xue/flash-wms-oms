package com.flash.auth.client.constant;

/**
 * 权限编码常量（与 sys_permission.perm_code 对齐，供 @PreAuthorize 引用）
 */
public final class PermissionCodes {

    public static final String SYS_USER_READ = "sys:user:read";
    public static final String SYS_USER_WRITE = "sys:user:write";
    public static final String SYS_ROLE_READ = "sys:role:read";
    public static final String SYS_ROLE_WRITE = "sys:role:write";
    public static final String SYS_USER_ROLE_ASSIGN = "sys:user-role:assign";
    public static final String SYS_PERMISSION_READ = "sys:permission:read";
    public static final String SYS_PERMISSION_ASSIGN = "sys:permission:assign";

    public static final String MDM_READ = "mdm:read";
    public static final String MDM_WRITE = "mdm:write";

    public static final String OMS_ORDER_READ = "oms:order:read";
    public static final String OMS_ORDER_WRITE = "oms:order:write";

    public static final String WMS_INVENTORY_READ = "wms:inventory:read";
    public static final String WMS_INVENTORY_WRITE = "wms:inventory:write";

    public static final String ADMIN_AI_READ = "admin:ai:read";

    private PermissionCodes() {
    }
}
