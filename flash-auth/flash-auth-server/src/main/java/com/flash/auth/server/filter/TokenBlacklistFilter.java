package com.flash.auth.server.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flash.auth.server.service.TokenBlacklistService;
import com.flash.auth.client.constant.AuthConstants;
import com.flash.common.core.result.Result;
import com.flash.common.core.result.ResultCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Token 黑名单过滤器：注销后的 JWT 立即失效。
 * 兼容直连（Authorization）与经网关（X-Flash-Access-Token）两种来源。
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
public class TokenBlacklistFilter extends OncePerRequestFilter {

    private final TokenBlacklistService tokenBlacklistService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = resolveAccessToken(request);
        if (StringUtils.hasText(token) && tokenBlacklistService.isRevoked(token)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(response.getWriter(), Result.error(ResultCode.TOKEN_INVALID));
            return;
        }
        chain.doFilter(request, response);
    }

    /**
     * 优先 Authorization Bearer；网关剥离后回退 X-Flash-Access-Token。
     */
    static String resolveAccessToken(HttpServletRequest request) {
        String authHeader = request.getHeader(AuthConstants.HEADER_AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith(AuthConstants.BEARER_PREFIX)) {
            return authHeader.substring(AuthConstants.BEARER_PREFIX.length()).trim();
        }
        String forwarded = request.getHeader(AuthConstants.HEADER_ACCESS_TOKEN);
        if (StringUtils.hasText(forwarded)) {
            return forwarded.trim();
        }
        return null;
    }
}
