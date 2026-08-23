package com.flash.oms.service.support;

import com.flash.oms.entity.OmsOrderItem;

import java.util.List;

/**
 * 预占链路阶段一（有锁短事务）产出：锁释放后再执行 WMS RPC。
 */
public record ReserveLockResult(
        // 是否继续执行
        boolean proceed,
        Long warehouseId,
        String orderNo,
        Long orderId,
        List<OmsOrderItem> items) {

    public static ReserveLockResult skip() {
        return new ReserveLockResult(false, null, null, null, null);
    }
}
