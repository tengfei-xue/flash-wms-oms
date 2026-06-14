package com.flash.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

/**
 * 响应式网关统一跨域全放行配置
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Configuration
public class CorsConfig {
    private static final long MAX_AGE = 3600L;

    @Bean
    public CorsWebFilter corsWebFilter() {
        CorsConfiguration config = new CorsConfiguration();

        // 1. 允许前端源域名跨域
        config.addAllowedOriginPattern("*");
        // 2. 允许携带 Cookie / 认证凭证
        config.setAllowCredentials(true);
        // 3. 允许前端携带的所有 HTTP 请求头
        config.addAllowedHeader("*");
        // 4. 允许前端的所有请求方法（GET, POST, PUT, DELETE, OPTIONS）
        config.addAllowedMethod("*");
        // 5. 预检请求（OPTIONS）的缓存时间：3600秒内浏览器无需重复发起预检
        config.setMaxAge(MAX_AGE);
        // 6. 添加 CORS 配置到源中
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        // 对网关全网所有路由路径生效
        source.registerCorsConfiguration("/**", config);

        return new CorsWebFilter(source);
    }
}