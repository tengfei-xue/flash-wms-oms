package com.flash.admin.controller.ai;

import com.flash.admin.client.AiServiceClient;
import com.flash.admin.dto.ai.AiRagSuggestRequest;
import com.flash.auth.client.constant.PermissionCodes;
import com.flash.common.core.result.Result;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Admin AI 客服建议只读入口：转发 flash-ai-service，只出建议、不改订单/库存。
 */
@RestController
@RequestMapping("/ai/rag")
@RequiredArgsConstructor
public class AiRagController {

    private final AiServiceClient aiServiceClient;

    /**
     * 客服建议试算（代理 AI POST /api/rag/suggest）
     */
    @PostMapping("/suggest")
    @PreAuthorize("hasAuthority('" + PermissionCodes.ADMIN_AI_READ + "')")
    public Result<Object> suggest(@Valid @RequestBody AiRagSuggestRequest requestBody, HttpServletRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("orderNo", requestBody.getOrderNo());
        body.put("complaint", requestBody.getComplaint());
        if (requestBody.getSessionId() != null && !requestBody.getSessionId().isBlank()) {
            body.put("sessionId", requestBody.getSessionId());
        }
        return aiServiceClient.suggest(body, request.getHeader(HttpHeaders.AUTHORIZATION));
    }
}
