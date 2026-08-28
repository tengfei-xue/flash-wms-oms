package com.flash.admin.controller.ai;

import com.flash.admin.client.AiServiceClient;
import com.flash.auth.client.constant.PermissionCodes;
import com.flash.common.core.result.Result;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin AI 预警只读入口：转发 flash-ai-service，不写 OMS/WMS 交易。
 */
@RestController
@RequestMapping("/ai/alerts")
@RequiredArgsConstructor
public class AiAlertController {

    private final AiServiceClient aiServiceClient;

    /**
     * 最新库存预警（代理 AI GET /api/alerts/latest）
     */
    @GetMapping("/latest")
    @PreAuthorize("hasAuthority('" + PermissionCodes.ADMIN_AI_READ + "')")
    public Result<Object> latest(HttpServletRequest request) {
        return aiServiceClient.getLatestAlert(request.getHeader(HttpHeaders.AUTHORIZATION));
    }

    /**
     * 预警历史分页（代理 AI GET /api/alerts/history）
     */
    @GetMapping("/history")
    @PreAuthorize("hasAuthority('" + PermissionCodes.ADMIN_AI_READ + "')")
    public Result<Object> history(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int pageSize,
            HttpServletRequest request) {
        return aiServiceClient.getAlertHistory(page, pageSize, request.getHeader(HttpHeaders.AUTHORIZATION));
    }
}
