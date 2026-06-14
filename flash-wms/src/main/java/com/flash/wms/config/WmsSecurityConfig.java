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
 * WMS 本地安全策略：Filter / EntryPoint / AccessDeniedHandler 由 flash-auth-client 自动装配，
 * 本类仅负责组装 {@link SecurityFilterChain} 与白名单策略。
 *
 * @author 薛腾飞
 * @since 1.0.0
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
