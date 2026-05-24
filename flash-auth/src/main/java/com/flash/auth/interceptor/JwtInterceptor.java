package com.flash.auth.interceptor;

import com.flash.auth.util.JwtTokenProvider;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;

/**
 * JWT拦截器
 */

@Component
@RequiredArgsConstructor
public class JwtInterceptor extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        // 获取请求头中的JWT
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        // 验证JWT是否有效
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            // 获取token并验证
            String token = authHeader.substring(7);
            // 验证token
            if (jwtTokenProvider.validateToken(token)) {
                // 获取用户名并创建认证对象
                String username = jwtTokenProvider.getUsername(token);
                // 创建认证对象
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(username, null, Collections.emptyList());
                // 设置认证对象到安全上下文中
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }
        filterChain.doFilter(request, response);
    }
}
