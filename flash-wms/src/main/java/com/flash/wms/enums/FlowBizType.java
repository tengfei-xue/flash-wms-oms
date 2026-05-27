package com.flash.wms.enums;

/**
 * 库存流水业务类型
 */
public enum FlowBizType {

    /**
     * 采购入库
     */
    INBOUND,
    /**
     * 销售出库
     */
    OUTBOUND,
    /**
     * 锁定
     */
    LOCK,
    /**
     * 解锁
     */
    UNLOCK,
    /**
     * 调拨
     */
    ADJUST
}
