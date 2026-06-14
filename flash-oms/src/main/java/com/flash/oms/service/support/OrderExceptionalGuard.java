package com.flash.oms.service.support;

import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.oms.entity.OmsOrder;
import com.flash.oms.enums.OrderStatus;

/**
 * 异常态订单守卫：WMS 预占异常 / 出库确认异常 期间禁止一切常规业务推进。
 */
public final class OrderExceptionalGuard {

    private OrderExceptionalGuard() {
    }

    /**
     * 拦截 pay / allocate / pick / pack / deliver / sign / cancel 等常规动作。
     */
    public static void rejectRegularAction(OmsOrder order, String action) {
        if (order.getStatus() == OrderStatus.WMS_PROCESSING) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR.getCode(),
                    "[WMS预占进行中] 订单号 " + order.getOrderNo() + " 禁止执行 " + action
                            + "，请等待预占 RPC 完成");
        }
        if (order.getStatus() == OrderStatus.DELIVER_PROCESSING) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR.getCode(),
                    "[出库确认进行中] 订单号 " + order.getOrderNo() + " 禁止执行 " + action
                            + "，请等待 confirm RPC 完成");
        }
        if (order.getStatus() == OrderStatus.WMS_EXCEPTIONAL) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR.getCode(),
                    "[WMS预占异常态] 订单号 " + order.getOrderNo() + " 禁止执行 " + action
                            + "，请等待 MQ/运维触发二次预占治愈，或联系客服处理");
        }
        if (order.getStatus() == OrderStatus.DELIVER_EXCEPTIONAL) {
            throw new BusinessException(ResultCode.ORDER_STATUS_ERROR.getCode(),
                    "[出库确认异常态] 订单号 " + order.getOrderNo() + " 禁止执行 " + action
                            + "，请调用出库重试（deliver）触发幂等 confirm 治愈");
        }
    }
}
