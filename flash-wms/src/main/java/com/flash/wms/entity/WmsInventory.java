package com.flash.wms.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.flash.common.core.data.TimeAuditEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 仓库SKU库存表（三账） {@code wms_inventory}
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_inventory")
public class WmsInventory extends TimeAuditEntity {
    /**
     * 主键
     */
    private Long id;

    /**
     * 仓库ID
     */
    private Long warehouseId;

    /**
     * SKU主键（库内关联）
     */
    private Long skuId;

    /**
     * SKU编码（冗余，对外/API/Redis）
     */
    private String skuCode;

    /**
     * 物理库存
     */
    private Integer physicalQty;

    /**
     * 锁定库存
     */
    private Integer lockedQty;

    /**
     * 可用库存
     */
    private Integer availableQty;

    /**
     * 安全库存
     */
    private Integer safetyStock;

    /**
     * 乐观锁版本号
     */
    @Version
    private Integer version;

    /**
     * 最后入库时间
     */
    private LocalDateTime lastInboundTime;

    /**
     * 最后出库时间
     */
    private LocalDateTime lastOutboundTime;
}
