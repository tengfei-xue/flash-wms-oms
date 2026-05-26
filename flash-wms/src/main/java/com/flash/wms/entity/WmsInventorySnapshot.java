package com.flash.wms.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 库存日终快照表 {@code wms_inventory_snapshot}
 */
@Data
@TableName("wms_inventory_snapshot")
public class WmsInventorySnapshot implements Serializable {

    /**
     * 主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 快照日期
     */
    private LocalDate snapshotDate;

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
     * 日终物理库存
     */
    private Integer physicalQty;

    /**
     * 日终可用库存
     */
    private Integer availableQty;

    /**
     * 日终锁定库存
     */
    private Integer lockedQty;

    /**
     * 当日出库量
     */
    private Integer dailyOutQty;

    /**
     * 当日销量
     */
    private Integer dailySalesQty;

    /**
     * 周转天数
     */
    private BigDecimal turnoverDays;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
