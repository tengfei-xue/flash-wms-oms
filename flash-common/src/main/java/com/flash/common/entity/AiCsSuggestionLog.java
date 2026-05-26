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
 * AI客服话术推荐日志表 {@code ai_cs_suggestion_log}
 */
@Data
@TableName("ai_cs_suggestion_log")
public class AiCsSuggestionLog implements Serializable {

    /**
     * 主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 订单号
     */
    private String orderNo;

    /**
     * 用户投诉内容
     */
    private String complaint;

    /**
     * 推荐话术
     */
    private String suggestion;

    /**
     * 引用SOP标题，逗号分隔
     */
    private String referencedSops;

    /**
     * 来源：llm/mock
     */
    private String source;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
