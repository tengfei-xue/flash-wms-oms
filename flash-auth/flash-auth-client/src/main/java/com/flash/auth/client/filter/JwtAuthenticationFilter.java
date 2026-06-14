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
 * 无状态身份增强过滤器：负责将网关明文 Header 或本地 JWT 解析结果写入 {@link SecurityContextHolder}。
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
     * 是否在 AsyncDispatcherServlet 中跳过过滤器
     */
    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    /**
     * 是否在 ErrorDispatcherServlet 中跳过过滤器
     */
    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        // ── 内网 RPC 绿色通道：InternalRpcSecretFilter 已验钥并注入系统主体，禁止二次覆盖 ──
        if (Boolean.TRUE.equals(request.getAttribute(AuthConstants.ATTR_INTERNAL_RPC_AUTHENTICATED))) {
            if (log.isDebugEnabled()) {
                log.debug("检测到内网 RPC 授信标记，跳过 JWT 外网身份解析: uri={}", request.getRequestURI());
            }
            chain.doFilter(request, response);
            return;
        }
        if (SecurityContextHolder.getContext().getAuthentication() != null
                && SecurityContextHolder.getContext().getAuthentication().getPrincipal() instanceof SecurityLoginUser existing
                && existing.getRoles().contains(AuthConstants.ROLE_INTERNAL_RPC)) {
            if (log.isDebugEnabled()) {
                log.debug("SecurityContext 已存在 {} 主体，跳过 JWT 外网身份解析", AuthConstants.ROLE_INTERNAL_RPC);
            }
            chain.doFilter(request, response);
            return;
        }

        // ── 通道一：网关明文绿色通道（零 JWT 算力开销）────────────────────────
        String gatewayUserId = request.getHeader(AuthConstants.HEADER_USER_ID);
        if (StringUtils.hasText(gatewayUserId)) {
            try {
                Long userId = Long.parseLong(gatewayUserId.trim());
                String rolesRaw = request.getHeader(AuthConstants.HEADER_USER_ROLE);
                List<String> roles = parseRoles(rolesRaw);

                SecurityLoginUser loginUser = new SecurityLoginUser(
                        userId, "sys_user_" + userId, roles, true);
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities());
                SecurityContextHolder.getContext().setAuthentication(authentication);

                if (log.isDebugEnabled()) {
                    log.debug("网关明文身份注入成功: userId={}, roles={}", userId, roles);
                }
                chain.doFilter(request, response);
                return;
            } catch (NumberFormatException ex) {
                log.warn("网关明文 Header {} 格式非法，回退 JWT 兜底通道: value={}",
                        AuthConstants.HEADER_USER_ID, gatewayUserId);
            }
        }

        // ── 通道二：本地直连 JWT 兜底通道 ─────────────────────────────────────
        String authHeader = request.getHeader(AuthConstants.HEADER_AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith(AuthConstants.BEARER_PREFIX)) {
            String token = authHeader.substring(AuthConstants.BEARER_PREFIX.length());
            if (jwtSupport.validateToken(token)) {
                SecurityLoginUser loginUser = jwtSupport.parseLoginUser(token);
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities());
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }

        chain.doFilter(request, response);
    }

    /**
     * 解析网关下发的逗号分隔角色列表
     */
    private static List<String> parseRoles(String rolesRaw) {
        if (!StringUtils.hasText(rolesRaw)) {
            return List.of();
        }
        return Arrays.stream(rolesRaw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }
}
