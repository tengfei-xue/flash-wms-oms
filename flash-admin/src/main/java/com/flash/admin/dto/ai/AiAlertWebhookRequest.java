package com.flash.admin.dto.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * AI 预警 Webhook 载荷
 */
@Data
public class AiAlertWebhookRequest {

    @NotBlank(message = "generatedAt 不能为空")
    private String generatedAt;

    @NotBlank(message = "level 不能为空")
    private String level;

    @NotBlank(message = "summary 不能为空")
    private String summary;

    @NotNull(message = "items 不能为空")
    @Valid
    private List<RiskItem> items;

    @NotNull(message = "meta 不能为空")
    @Valid
    private Meta meta;

    @Data
    public static class RiskItem {
        private Long warehouseId;
        private String skuCode;
        private String skuName;
        private Integer availableQty;
        private Integer redisAvailableQty;
        private Double dailySalesVelocity;
        private Double daysToStockout;
        private String riskLevel;
        private String reason;
        private Integer safetyStock;
    }

    @Data
    public static class Meta {
        private String dataSource;
        private String generationSource;
        private String llmModel;
        private Integer ruleThresholdDays;
        private String promptVersion;
    }
}
