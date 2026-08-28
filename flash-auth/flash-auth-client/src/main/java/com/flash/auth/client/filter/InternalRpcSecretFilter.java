package com.flash.auth.client.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flash.auth.client.constant.AuthConstants;
import com.flash.auth.client.dto.SecurityLoginUser;
import com.flash.auth.client.properties.SecurityProperties;
import com.flash.common.core.result.Result;
import com.flash.common.core.result.ResultCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * 内网 RPC 过滤器：校验 {@code X-Flash-Internal-Secret} 请求头
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public class InternalRpcSecretFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(InternalRpcSecretFilter.class);

    private final SecurityProperties securityProperties;
    private final ObjectMapper objectMapper;

    public InternalRpcSecretFilter(SecurityProperties securityProperties, ObjectMapper objectMapper) {
        this.securityProperties = securityProperties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // 获取请求头中的内网密钥
        String providedSecret = request.getHeader(AuthConstants.HEADER_INTERNAL_RPC_SECRET);
        if (!StringUtils.hasText(providedSecret)) {
            chain.doFilter(request, response);
            return;
        }
        // 获取配置文件中的内网密钥
        String configuredSecret = securityProperties.getInternalSecret();
        if (!StringUtils.hasText(configuredSecret)) {
            writeForbidden(response, "内网 RPC 密钥未配置");
            return;
        }
        // 验证密钥是否合法一致
        if (!constantTimeEquals(configuredSecret, providedSecret)) {
            writeForbidden(response, "非法内网 RPC 调用");
            return;
        }
        SecurityLoginUser rpcUser = new SecurityLoginUser(
                AuthConstants.SYSTEM_OPERATOR_ID,
                "system_internal_rpc",
                List.of(AuthConstants.ROLE_INTERNAL_RPC),
                true);
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(rpcUser, null, rpcUser.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(authentication);
        request.setAttribute(AuthConstants.ATTR_INTERNAL_RPC_AUTHENTICATED, Boolean.TRUE);

        // 记录日志
        if (log.isDebugEnabled()) {
            log.debug("内网 RPC 密钥验真成功，已注入 {} 系统主体: uri={}, method={}",
                    AuthConstants.ROLE_INTERNAL_RPC,
                    request.getRequestURI(),
                    request.getMethod());
        }

        chain.doFilter(request, response);
    }

    private void writeForbidden(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), Result.error(ResultCode.FORBIDDEN.getCode(), message));
    }

    private boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }
}
