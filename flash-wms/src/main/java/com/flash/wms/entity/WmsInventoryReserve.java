package com.flash.wms.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.core.data.TimeAuditEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 库存预占/锁定明细表 {@code wms_inventory_reserve}
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_inventory_reserve")
public class WmsInventoryReserve extends TimeAuditEntity {
    /**
     * 主键
     */
    private Long id;

    /**
     * 预占单号
     */
    private String reserveNo;

    /**
     * 订单头ID
     */
    private Long orderId;

    /**
     * 订单号
     */
    private String orderNo;

    /**
     * 订单行ID
     */
    private Long orderItemId;

    /**
     * 仓库ID
     */
    private Long warehouseId;

    /**
     * SKU主键
     */
    private Long skuId;

    /**
     * SKU编码
     */
    private String skuCode;

    /**
     * 预占数量
     */
    private Integer reserveQty;

    /**
     * 状态：LOCKED/DEDUCTED/RELEASED
     */
    private String reserveStatus;

    /**
     * 预占过期时间
     */
    private LocalDateTime expireTime;
}
