package com.flash.wms.config;

import com.flash.auth.client.filter.JwtAuthenticationFilter;
import com.flash.auth.client.handler.RestAccessDeniedHandler;
import com.flash.auth.client.handler.RestAuthenticationEntryPoint;
import com.flash.auth.client.properties.SecurityProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * 安全配置类，用于配置安全相关的bean
 */

@Configuration
@EnableWebSecurity // 启用Web安全配置
@EnableConfigurationProperties(SecurityProperties.class) // 启用配置属性
public class WmsSecurityConfig {

    @Bean
    @ConditionalOnProperty(prefix = "flash.security", name = "enabled", havingValue = "true")
    public SecurityFilterChain wmsJwtSecurityFilterChain(
            HttpSecurity http,
            SecurityProperties securityProperties,
            JwtAuthenticationFilter jwtAuthenticationFilter,
            RestAuthenticationEntryPoint authenticationEntryPoint,
            RestAccessDeniedHandler accessDeniedHandler) throws Exception {
        // 获取白名单URL
        String[] permitUrls = securityProperties.getPermitUrls().toArray(new String[0]);
        // 禁用CSRF保护
        http.csrf(AbstractHttpConfigurer::disable)
                // 设置会话管理策略为无状态
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // 设置异常处理
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                // 设置授权请求
                .authorizeHttpRequests(auth -> {
                    // 设置白名单URL
                    auth.requestMatchers(permitUrls).permitAll();
                    auth.anyRequest().authenticated();
                })
                // 添加JWT认证过滤器
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /**
     * 全局白名单配置
     * 当 {@link SecurityProperties# enabled} 为 {@code false} 时生效
     */
    @Bean
    @ConditionalOnProperty(prefix = "flash.security", name = "enabled", havingValue = "false", matchIfMissing = true)
    public SecurityFilterChain wmsPermitAllSecurityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }
}
