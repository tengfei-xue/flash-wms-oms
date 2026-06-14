package com.flash.common.core.result;

/**
 * 统一业务状态码枚举
 * <p>
 * 全平台（Auth / OMS / WMS）共用，禁止在业务代码中使用魔法数字。
 * </p>
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public enum ResultCode {

    SUCCESS(200, "操作成功"),
    BAD_REQUEST(400, "请求参数错误"),
    UNAUTHORIZED(401, "未授权"),
    FORBIDDEN(403, "禁止访问"),
    NOT_FOUND(404, "资源不存在"),
    CONFLICT(409, "数据冲突或正在处理中"),
    INTERNAL_SERVER_ERROR(500, "系统内部错误"),
    /** 与 INTERNAL_SERVER_ERROR 同码，兼容历史调用 */
    INTERNAL_ERROR(500, "系统内部错误"),

    STOCK_NOT_ENOUGH(1001, "库存不足"),
    ORDER_STATUS_ERROR(1002, "订单状态不允许此操作"),
    DUPLICATE_REQUEST(1003, "重复请求"),
    REPEATED_SUBMIT(1003, "重复提交，请勿频繁操作"),
    RESERVE_NOT_FOUND(1004, "无可用预占记录"),
    DATA_EXISTS(1005, "数据已存在"),
    DATA_IN_USE(1006, "数据被引用无法删除"),
    INVENTORY_BALANCE_ERROR(1007, "库存三账不平衡"),
    ORDER_AMOUNT_RISK(1008, "订单金额风控拒单"),
    ACCOUNT_DISABLED(1009, "账号已禁用"),
    TOKEN_INVALID(1010, "令牌无效"),
    TOKEN_EXPIRED(1011, "令牌已过期"),
    LOGIN_LOCKED(1012, "登录失败次数过多，请稍后再试"),
    INTERFACE_OUTER_INVOKE_ERROR(1013, "外部服务调用失败"),
    INTERFACE_OUTER_INVOKE_UNKNOWN(1014, "外部服务调用结果未知");

    private final int code;
    private final String message;

    ResultCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
