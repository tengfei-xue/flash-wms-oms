package com.flash.common.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI库存预警记录表 {@code ai_inventory_alert}
 */
@Data
@TableName("ai_inventory_alert")
public class AiInventoryAlert implements Serializable {

    /**
     * 主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 预警编号
     */
    private String alertNo;

    /**
     * 预警级别：INFO/WARNING/CRITICAL
     */
    private String alertLevel;

    /**
     * 预警摘要
     */
    private String summary;

    /**
     * 风险SKU列表JSON
     */
    private String riskItemsJson;

    /**
     * 生成时间
     */
    private LocalDateTime generatedAt;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
