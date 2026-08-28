package com.flash.admin.controller.ai;

import com.flash.admin.dto.ai.AiAlertWebhookRequest;
import com.flash.admin.service.ai.AiAlertWebhookService;
import com.flash.auth.client.constant.PermissionExpressions;
import com.flash.common.core.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * AI → Admin 预警 Webhook 接收端

 */
@RestController
@RequestMapping("/ai/alerts")
@RequiredArgsConstructor
public class AiAlertWebhookController {

    private final AiAlertWebhookService aiAlertWebhookService;

    /**
     * 接收 raw 模式 flashAlert JSON。
     */
    @PostMapping("/webhook")
    @PreAuthorize(PermissionExpressions.INTERNAL_RPC)
    public Result<Map<String, Object>> receive(@Valid @RequestBody AiAlertWebhookRequest body) {
        return Result.success(aiAlertWebhookService.handle(body));
    }
}
