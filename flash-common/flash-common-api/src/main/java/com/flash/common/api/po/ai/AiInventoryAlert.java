package com.flash.common.api.po.ai;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 库存预警记录模型
 * <p>
 * 映射数据库表 ai_inventory_alert。存储 AI 服务定时扫描库存后
 * 生成的预警记录，包含预警级别（INFO / WARNING / CRITICAL）、
 * 摘要文本及风险 SKU 列表 JSON。该表为追加写入的 AI 产出日志，
 * 不含逻辑删除与更新字段，因此不继承 BaseEntity。
 * </p>
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@TableName("ai_inventory_alert")
public class AiInventoryAlert implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键 ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 预警编号
     * <p>唯一索引 (uk_alert_no)，AI 服务生成的全局唯一预警凭证号</p>
     */
    private String alertNo;

    /**
     * 预警级别
     * <p>INFO：提示，WARNING：警告，CRITICAL：严重</p>
     */
    private String alertLevel;

    /**
     * 预警摘要
     * <p>AI 生成的自然语言摘要，描述当前库存风险概况</p>
     */
    private String summary;

    /**
     * 风险 SKU 列表 JSON
     * <p>结构化存储涉及风险的 SKU 明细，供前端渲染或二次分析</p>
     */
    private String riskItemsJson;

    /**
     * 元数据 JSON
     * <p>存储 AI 服务执行时的环境、配置等元数据，便于溯源与分析</p>
     */
    private String metaJson;
    /**
     * 负载 JSON
     * <p>存储 AI 服务执行时的输入、输出等负载数据，便于溯源与分析</p>
     */
    private String payloadJson;


    /**
     * 预警生成时间
     * <p>AI 服务实际完成分析的时间点，索引 (idx_generated_at)</p>
     */
    private LocalDateTime generatedAt;

    /**
     * 记录入库时间
     */
    private LocalDateTime createTime;
}
