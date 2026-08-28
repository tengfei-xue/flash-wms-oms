package com.flash.auth.client.config;

import com.flash.auth.client.filter.JwtAuthenticationFilter;
import com.flash.auth.client.handler.RestAccessDeniedHandler;
import com.flash.auth.client.handler.RestAuthenticationEntryPoint;
import com.flash.auth.client.properties.SecurityProperties;
import com.flash.auth.client.utils.ResourceServerSecuritySupport;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 资源服务（OMS/WMS/Admin）统一 SecurityFilterChain 自动装配。
 * <p>
 * 认证中心 flash-auth-server 须在配置中设置 {@code flash.security.resource-server-auto-configure=false} 以免冲突。
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "flash.security", name = "resource-server-auto-configure", havingValue = "true", matchIfMissing = true)
@EnableWebSecurity
@EnableConfigurationProperties(SecurityProperties.class)
public class ResourceServerSecurityAutoConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "flash.security", name = "enabled", havingValue = "true")
    @ConditionalOnMissingBean(name = "resourceServerJwtSecurityFilterChain")
    public SecurityFilterChain resourceServerJwtSecurityFilterChain(
            HttpSecurity http,
            SecurityProperties securityProperties,
            JwtAuthenticationFilter jwtAuthenticationFilter,
            RestAuthenticationEntryPoint authenticationEntryPoint,
            RestAccessDeniedHandler accessDeniedHandler) throws Exception {
        ResourceServerSecuritySupport.applyJwtResourceServer(
                http, securityProperties, jwtAuthenticationFilter, authenticationEntryPoint, accessDeniedHandler);
        return http.build();
    }

    @Bean
    @ConditionalOnProperty(prefix = "flash.security", name = "enabled", havingValue = "false", matchIfMissing = true)
    @ConditionalOnMissingBean(name = "resourceServerPermitAllSecurityFilterChain")
    public SecurityFilterChain resourceServerPermitAllSecurityFilterChain(HttpSecurity http) throws Exception {
        ResourceServerSecuritySupport.applyPermitAll(http);
        return http.build();
    }
}
