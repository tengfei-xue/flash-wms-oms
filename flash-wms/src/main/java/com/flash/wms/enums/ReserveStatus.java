package com.flash.wms.enums;

/**
 * 预占状态，对应 wms_inventory_reserve.reserve_status
 */
public enum ReserveStatus {

    /**
     * 已锁定可用库存
     */
    LOCKED,
    /**
     * 已出库扣减
     */
    DEDUCTED,
    /**
     * 已释放回可用
     */
    RELEASED
}
