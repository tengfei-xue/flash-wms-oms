package com.flash.gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flash.auth.client.constant.AuthConstants;
import com.flash.auth.client.dto.SecurityLoginUser;
import com.flash.auth.client.utils.JwtSupport;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.Result;
import com.flash.common.core.result.ResultCode;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.PathContainer;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 网关层全局安全过滤器：边界 JWT 验签 + 注销黑名单校验 + 身份 Header 透传。
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Component
public class SecurityAuthFilter implements GlobalFilter, Ordered {

    /**
     * WebFlux 响应式路径解析器
     */
    private final PathPatternParser pathParser = new PathPatternParser();

    /**
     * 免鉴权白名单原始模式（Ant 风格，启动时预编译为 {@link PathPattern} 对象缓存）
     */
    private static final String[] WHITELIST = {
            "/auth/login", // 登录
            "/auth/register", // 注册
            "/v3/api-docs/**" // OpenAPI 文档
    };

    /**
     * 启动时预编译的白名单 PathPattern 列表，避免 filter 热路径重复 parse
     */
    private final List<PathPattern> whitelistPatterns;
    private final ObjectMapper objectMapper;
    private final JwtSupport jwtSupport;
    private final ReactiveStringRedisTemplate redisTemplate;

    public SecurityAuthFilter(ObjectMapper objectMapper,
                              JwtSupport jwtSupport,
                              ReactiveStringRedisTemplate redisTemplate) {
        this.objectMapper = objectMapper;
        this.jwtSupport = jwtSupport;
        this.redisTemplate = redisTemplate;
        this.whitelistPatterns = List.of(WHITELIST).stream()
                .map(pathParser::parse)
                .collect(Collectors.toUnmodifiableList());
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        // 获取请求路径
        String path = exchange.getRequest().getURI().getPath();


        // ── 白名单放行 ──────────────────────────────────────────────
        if (isWhitelisted(path)) {
            return chain.filter(exchange);
        }

        // ── JWT 验签 → 身份清洗 → 明文 Header 透传 ─────────────────
        String authorization = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (!StringUtils.hasText(authorization) || !authorization.startsWith(AuthConstants.BEARER_PREFIX)) {
            return writeJsonResponse(exchange, HttpStatus.UNAUTHORIZED, Result.error(ResultCode.UNAUTHORIZED));
        }

        String token = authorization.substring(AuthConstants.BEARER_PREFIX.length()).trim();
        SecurityLoginUser loginUser;
        try {
            // 真实 HMAC 验签：伪造、篡改、过期 Token 均抛出 BusinessException
            jwtSupport.requireValidToken(token);
            loginUser = jwtSupport.parseLoginUser(token);
            if (loginUser.getUserId() == null) {
                return writeJsonResponse(exchange, HttpStatus.UNAUTHORIZED, Result.error(ResultCode.UNAUTHORIZED));
            }
        } catch (BusinessException | IllegalArgumentException ex) {
            return writeJsonResponse(exchange, HttpStatus.UNAUTHORIZED, Result.error(ResultCode.UNAUTHORIZED));
        }

        // 注销黑名单：必须在网关拦截，否则下游仅靠明文身份 Header 会绕过失效
        return redisTemplate.hasKey(AuthConstants.TOKEN_BLACKLIST_KEY_PREFIX + token)
                .defaultIfEmpty(false)
                .flatMap(revoked -> {
                    if (Boolean.TRUE.equals(revoked)) {
                        return writeJsonResponse(exchange, HttpStatus.UNAUTHORIZED,
                                Result.error(ResultCode.TOKEN_INVALID));
                    }
                    return forwardWithIdentity(exchange, chain, token, loginUser);
                });
    }

    /**
     * 明文 Header 透传：供 auth-server 注销写入黑名单 / 本地黑名单过滤器使用
     */
    private Mono<Void> forwardWithIdentity(ServerWebExchange exchange,
                                           GatewayFilterChain chain,
                                           String token,
                                           SecurityLoginUser loginUser) {
        String userId = String.valueOf(loginUser.getUserId());
        String userRole = loginUser.getRoles().isEmpty()
                ? ""
                : String.join(",", loginUser.getRoles());
        String userPerm = loginUser.getPermissions().isEmpty()
                ? ""
                : String.join(",", loginUser.getPermissions());

        // 剥离原始 JWT，注入明文身份 Header，下游微服务无需重复验签
        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .headers(headers -> {
                    // 剥离原始 JWT
                    headers.remove(HttpHeaders.AUTHORIZATION);
                    // 供 auth-server 注销写入黑名单 / 本地黑名单过滤器使用
                    headers.set(AuthConstants.HEADER_ACCESS_TOKEN, token);
                    headers.set(AuthConstants.HEADER_USER_ID, userId);
                    headers.set(AuthConstants.HEADER_USER_NAME, loginUser.getUsername());
                    headers.set(AuthConstants.HEADER_USER_ROLE, userRole);
                    headers.set(AuthConstants.HEADER_USER_PERM, userPerm);
                })
                .build();

        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    /**
     * 白名单路径匹配：使用预编译 {@link PathPattern} 对请求路径做响应式友好匹配
     *
     * @param path 请求 URI 路径
     * @return 是否命中白名单
     */
    private boolean isWhitelisted(String path) {
        PathContainer pathContainer = PathContainer.parsePath(path);
        for (PathPattern pattern : whitelistPatterns) {
            if (pattern.matches(pathContainer)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 响应式 JSON 错误输出：通过 DataBuffer 异步写入标准 {@link Result} 结构
     *
     * @param exchange 当前请求上下文
     * @param status   HTTP 状态码
     * @param body     统一业务响应体
     * @return 异步完成信号
     */
    private Mono<Void> writeJsonResponse(ServerWebExchange exchange, HttpStatus status, Result<?> body) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(body);
            DataBuffer buffer = response.bufferFactory().wrap(bytes);
            return response.writeWith(Mono.just(buffer));
        } catch (JsonProcessingException e) {
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR);
            return response.setComplete();
        }
    }
}
