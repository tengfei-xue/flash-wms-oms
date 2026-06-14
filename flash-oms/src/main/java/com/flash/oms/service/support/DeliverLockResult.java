package com.flash.oms.service.support;

import com.flash.oms.entity.OmsOrder;

/**
 * 出库 confirm 链路阶段一（有锁短事务）产出。
 */
public record DeliverLockResult(
        DeliverLockOutcome outcome,
        OmsOrder order,
        boolean exceptionalRetry,
        boolean fromPacked) {

    public static DeliverLockResult skipDelivering(OmsOrder order) {
        return new DeliverLockResult(DeliverLockOutcome.ALREADY_DELIVERING, order, false, false);
    }

    public static DeliverLockResult skipOther() {
        return new DeliverLockResult(DeliverLockOutcome.SKIP, null, false, false);
    }

    public enum DeliverLockOutcome {
        PROCEED,
        ALREADY_DELIVERING,
        SKIP
    }
}
