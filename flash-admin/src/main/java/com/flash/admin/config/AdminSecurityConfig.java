package com.flash.admin.config;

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
 * Admin 本地安全策略：Filter 由 flash-auth-client 自动装配，本类仅组装 SecurityFilterChain
 */
@Configuration
@EnableWebSecurity // 启用Web安全配置
@EnableConfigurationProperties(SecurityProperties.class) // 启用Security属性配置
public class AdminSecurityConfig {

    @Bean // 定义JWT安全过滤器
    @ConditionalOnProperty(prefix = "flash.security", name = "enabled", havingValue = "true")
    public SecurityFilterChain adminJwtSecurityFilterChain(
            HttpSecurity http,
            SecurityProperties securityProperties,
            JwtAuthenticationFilter jwtAuthenticationFilter,
            RestAuthenticationEntryPoint authenticationEntryPoint,
            RestAccessDeniedHandler accessDeniedHandler) throws Exception {
        String[] permitUrls = securityProperties.getPermitUrls().toArray(new String[0]);
        http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(permitUrls).permitAll();
                    auth.anyRequest().authenticated();
                })
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    @ConditionalOnProperty(prefix = "flash.security", name = "enabled", havingValue = "false", matchIfMissing = true)
    public SecurityFilterChain adminPermitAllSecurityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }
}
