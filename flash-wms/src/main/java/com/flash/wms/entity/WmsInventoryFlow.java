package com.flash.wms.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 库存流水表 {@code wms_inventory_flow}
 */
@Data
@TableName("wms_inventory_flow")
public class WmsInventoryFlow implements Serializable {

    /**
     * 主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 流水号
     */
    private String flowNo;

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
     * 业务类型：INBOUND/OUTBOUND/LOCK/UNLOCK/ADJUST
     */
    private String bizType;

    /**
     * 业务单号
     */
    private String bizNo;

    /**
     * 物理库存变动量
     */
    private Integer changePhysical;

    /**
     * 锁定库存变动量
     */
    private Integer changeLocked;

    /**
     * 可用库存变动量
     */
    private Integer changeAvailable;

    /**
     * 变动前物理库存
     */
    private Integer beforePhysical;

    /**
     * 变动后物理库存
     */
    private Integer afterPhysical;

    /**
     * 变动前锁定库存
     */
    private Integer beforeLocked;

    /**
     * 变动后锁定库存
     */
    private Integer afterLocked;

    /**
     * 变动前可用库存
     */
    private Integer beforeAvailable;

    /**
     * 变动后可用库存
     */
    private Integer afterAvailable;

    /**
     * 备注
     */
    private String remark;

    /**
     * 操作人ID
     */
    private Long operatorId;

    /**
     * 发生时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
