package com.flash.auth.client.filter;

import com.flash.auth.client.constant.AuthConstants;
import com.flash.auth.client.dto.SecurityLoginUser;
import com.flash.auth.client.utils.JwtSupport;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * JWT身份验证过滤器：负责将网关明文 Header 或本地 JWT 解析结果写入 {@link SecurityContextHolder}。
 * @author 薛腾飞
 * @since 1.0.0
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtSupport jwtSupport;

    public JwtAuthenticationFilter(JwtSupport jwtSupport) {
        this.jwtSupport = jwtSupport;
    }

    /**
     * 异步派发（如 SSE）时仍执行本过滤器，避免 SecurityContext 在 async 线程丢失身份。
     * 返回 false = 不跳过 = 继续过滤。
     */
    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    /**
     * 错误派发（如 forward 到 /error）时仍执行，保证异常链路能记录操作人。
     */
    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        // ── 内网 RPC 绿色通道：Servlet 层 InternalRpcSecretFilter 已验钥；SecurityContextHolderFilter 可能已清空上下文，此处需恢复 ──
        if (Boolean.TRUE.equals(request.getAttribute(AuthConstants.ATTR_INTERNAL_RPC_AUTHENTICATED))) {
            restoreInternalRpcAuthentication();
            chain.doFilter(request, response);
            return;
        }
        if (SecurityContextHolder.getContext().getAuthentication() != null
                && SecurityContextHolder.getContext().getAuthentication().getPrincipal() instanceof SecurityLoginUser existing
                && existing.getRoles().contains(AuthConstants.ROLE_INTERNAL_RPC)) {
            chain.doFilter(request, response);
            return;
        }

        // 通道一：网关验签后透传的明文身份（下游不再验 JWT）
        String gatewayUserId = request.getHeader(AuthConstants.HEADER_USER_ID);
        if (StringUtils.hasText(gatewayUserId)) {
            try {
                Long userId = Long.parseLong(gatewayUserId.trim());
                String username = resolveGatewayUsername(request, userId);
                List<String> roles = parseCsv(request.getHeader(AuthConstants.HEADER_USER_ROLE));
                List<String> permissions = parseCsv(request.getHeader(AuthConstants.HEADER_USER_PERM));

                SecurityLoginUser loginUser = new SecurityLoginUser(
                        userId, username, roles, permissions, true);
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities()));
                chain.doFilter(request, response);
                return;
            } catch (NumberFormatException ex) {
                log.warn("网关 Header {} 格式非法，回退 JWT 兜底: value={}",
                        AuthConstants.HEADER_USER_ID, gatewayUserId);
            }
        }

        // 通道二：直连微服务时的 JWT 兜底
        String authHeader = request.getHeader(AuthConstants.HEADER_AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith(AuthConstants.BEARER_PREFIX)) {
            String token = authHeader.substring(AuthConstants.BEARER_PREFIX.length());
            if (jwtSupport.validateToken(token)) {
                SecurityLoginUser loginUser = jwtSupport.parseLoginUser(token);
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities()));
            }
        }

        chain.doFilter(request, response);
    }

    /** Servlet 层 InternalRpcSecretFilter 写入的身份会被 SecurityContextHolderFilter 清空，须在 Security 链内恢复 */
    private static void restoreInternalRpcAuthentication() {
        var context = SecurityContextHolder.getContext();
        if (context.getAuthentication() != null
                && context.getAuthentication().getPrincipal() instanceof SecurityLoginUser existing
                && existing.getRoles().contains(AuthConstants.ROLE_INTERNAL_RPC)) {
            return;
        }
        SecurityLoginUser rpcUser = new SecurityLoginUser(
                AuthConstants.SYSTEM_OPERATOR_ID,
                "system_internal_rpc",
                List.of(AuthConstants.ROLE_INTERNAL_RPC),
                true);
        context.setAuthentication(
                new UsernamePasswordAuthenticationToken(rpcUser, null, rpcUser.getAuthorities()));
    }

    private String resolveGatewayUsername(HttpServletRequest request, Long userId) {
        String gatewayUsername = request.getHeader(AuthConstants.HEADER_USER_NAME);
        if (StringUtils.hasText(gatewayUsername)) {
            return gatewayUsername.trim();
        }
        return "user_" + userId;
    }

    private static List<String> parseCsv(String raw) {
        if (!StringUtils.hasText(raw)) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }
}
