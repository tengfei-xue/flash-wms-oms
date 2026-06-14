package com.flash.gateway.config;

import com.flash.auth.client.properties.JwtProperties;
import com.flash.auth.client.utils.JwtSupport;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 网关 JWT 验签 Bean 装配：仅注册 {@link JwtSupport}，不引入 auth-client 的 Servlet 过滤器链
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {

    @Bean
    public JwtSupport jwtSupport(JwtProperties properties) {
        return new JwtSupport(properties);
    }
}
