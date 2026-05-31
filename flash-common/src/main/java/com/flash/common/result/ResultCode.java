package com.flash.common.result;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ResultCode {

    SUCCESS(200, "操作成功"),
    BAD_REQUEST(400, "请求参数错误"),
    UNAUTHORIZED(401, "未授权"),
    FORBIDDEN(403, "禁止访问"),
    NOT_FOUND(404, "资源不存在"),
    INTERNAL_ERROR(500, "系统内部错误"),
    STOCK_NOT_ENOUGH(1001, "库存不足"),
    ORDER_STATUS_ERROR(1002, "订单状态不允许此操作"),
    DUPLICATE_REQUEST(1003, "重复请求"),
    RESERVE_NOT_FOUND(1004, "无可用预占记录"),
    DATA_EXISTS(1005, "数据已存在"),
    DATA_IN_USE(1006, "数据被引用无法删除"),
    INVENTORY_BALANCE_ERROR(1007, "库存三账不平衡"),
    ORDER_AMOUNT_RISK(1008, "订单金额风控拒单");

    private final int code;
    private final String message;
}
