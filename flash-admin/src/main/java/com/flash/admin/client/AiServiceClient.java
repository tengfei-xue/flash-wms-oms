package com.flash.admin.client;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flash.auth.client.properties.SecurityProperties;
import com.flash.common.api.client.constant.InternalRpcConstants;
import com.flash.common.core.result.Result;
import com.flash.common.core.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.Map;

/**
 * AI 服务只读 HTTP 客户端：转发 Admin 查询到 flash-ai-service。
 * <p>不写 OMS/WMS 交易，仅代理 alerts / rag suggest 等只读能力。</p>
 */
@Slf4j
@Component
public class AiServiceClient {

    private static final ParameterizedTypeReference<Result<Object>> RESULT_TYPE =
            new ParameterizedTypeReference<>() {};

    private final RestClient restClient;
    private final SecurityProperties securityProperties;
    private final ObjectMapper objectMapper;

    public AiServiceClient(
            @Value("${flash.ai.base-url:http://localhost:8000}") String baseUrl,
            SecurityProperties securityProperties,
            ObjectMapper objectMapper) {
        this.securityProperties = securityProperties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }

    /**
     * 代理 GET /api/alerts/latest
     */
    public Result<Object> getLatestAlert(String authorization) {
        return get("/api/alerts/latest", authorization);
    }

    /**
     * 代理 GET /api/alerts/history
     */
    public Result<Object> getAlertHistory(int page, int pageSize, String authorization) {
        try {
            Result<Object> body = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/alerts/history")
                            .queryParam("page", page)
                            .queryParam("pageSize", pageSize)
                            .build())
                    .headers(headers -> applyHeaders(headers, authorization))
                    .retrieve()
                    .body(RESULT_TYPE);
            return body != null ? body : Result.error(ResultCode.INTERFACE_OUTER_INVOKE_ERROR);
        } catch (RestClientResponseException e) {
            return toFailureResult(e);
        } catch (ResourceAccessException e) {
            log.warn("AI 服务超时或不可达: {}", e.getMessage());
            return Result.error(ResultCode.INTERFACE_OUTER_INVOKE_ERROR.getCode(), "AI 服务超时或不可达");
        }
    }

    /**
     * 代理 POST /api/rag/suggest（只出建议，不改订单/库存）
     */
    public Result<Object> suggest(Map<String, Object> requestBody, String authorization) {
        try {
            Result<Object> body = restClient.post()
                    .uri("/api/rag/suggest")
                    .headers(headers -> applyHeaders(headers, authorization))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(RESULT_TYPE);
            return body != null ? body : Result.error(ResultCode.INTERFACE_OUTER_INVOKE_ERROR);
        } catch (RestClientResponseException e) {
            return toFailureResult(e);
        } catch (ResourceAccessException e) {
            log.warn("AI 服务超时或不可达: {}", e.getMessage());
            return Result.error(ResultCode.INTERFACE_OUTER_INVOKE_ERROR.getCode(), "AI 服务超时或不可达");
        }
    }

    private Result<Object> get(String path, String authorization) {
        try {
            Result<Object> body = restClient.get()
                    .uri(path)
                    .headers(headers -> applyHeaders(headers, authorization))
                    .retrieve()
                    .body(RESULT_TYPE);
            return body != null ? body : Result.error(ResultCode.INTERFACE_OUTER_INVOKE_ERROR);
        } catch (RestClientResponseException e) {
            return toFailureResult(e);
        } catch (ResourceAccessException e) {
            log.warn("AI 服务超时或不可达: {}", e.getMessage());
            return Result.error(ResultCode.INTERFACE_OUTER_INVOKE_ERROR.getCode(), "AI 服务超时或不可达");
        }
    }

    /** 透传调用方 Bearer，并附带内网 RPC Secret（与 flash.security.internal-secret 一致） */
    private void applyHeaders(HttpHeaders headers, String authorization) {
        if (StringUtils.hasText(authorization)) {
            headers.set(HttpHeaders.AUTHORIZATION, authorization);
        }
        String secret = securityProperties.getInternalSecret();
        if (StringUtils.hasText(secret)) {
            headers.set(InternalRpcConstants.HEADER_INTERNAL_RPC_SECRET, secret);
        }
    }

    /** 下游非 2xx：优先透传 AI 的 Result JSON，否则返回统一失败码 */
    private Result<Object> toFailureResult(RestClientResponseException e) {
        String raw = e.getResponseBodyAsString();
        if (StringUtils.hasText(raw)) {
            try {
                return objectMapper.readValue(raw, new TypeReference<Result<Object>>() {});
            } catch (Exception parseEx) {
                log.debug("AI 错误响应非 Result JSON: {}", parseEx.getMessage());
            }
        }
        return Result.error(e.getStatusCode().value(), "AI 服务调用失败: HTTP " + e.getStatusCode().value());
    }
}
