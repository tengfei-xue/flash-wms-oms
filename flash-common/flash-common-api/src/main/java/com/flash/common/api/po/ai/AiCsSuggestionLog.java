package com.flash.common.api.po.ai;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 客服话术推荐日志模型
 * <p>
 * 映射数据库表 ai_cs_suggestion_log。记录 AI 客服助手针对用户投诉
 * 生成的推荐话术、引用的 SOP 文档及来源（llm / mock）。
 * 该表为追加写入的 AI 交互日志，不含逻辑删除与更新字段，因此不继承 BaseEntity。
 * </p>
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@TableName("ai_cs_suggestion_log")
public class AiCsSuggestionLog implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键 ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 关联订单号
     * <p>索引 (idx_order_no)，便于按订单追溯 AI 推荐历史</p>
     */
    private String orderNo;

    /**
     * 用户投诉内容
     * <p>客服输入或系统采集的用户原始诉求文本</p>
     */
    private String complaint;

    /**
     * AI 推荐话术
     * <p>基于 RAG 检索 SOP 后生成的客服回复建议</p>
     */
    private String suggestion;

    /**
     * 引用的 SOP 标题
     * <p>逗号分隔的 SOP 文档标题列表，用于溯源与质检</p>
     */
    private String referencedSops;

    /**
     * 推荐来源
     * <p>llm：大模型生成，mock：本地 Mock 数据（开发/测试环境）</p>
     */
    private String source;

    /**
     * 记录创建时间
     * <p>索引 (idx_create_time)，支持按时间范围检索</p>
     */
    private LocalDateTime createTime;
}
