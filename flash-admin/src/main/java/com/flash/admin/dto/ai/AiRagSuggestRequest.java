package com.flash.admin.dto.ai;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 客服建议试算请求（只读代理，不写 OMS/WMS 交易）
 */
@Data
public class AiRagSuggestRequest {

    /** 订单号 */
    @NotBlank(message = "订单号不能为空")
    private String orderNo;

    /** 用户投诉内容 */
    @NotBlank(message = "投诉内容不能为空")
    private String complaint;

    /** 多轮会话 ID（可选） */
    private String sessionId;
}
