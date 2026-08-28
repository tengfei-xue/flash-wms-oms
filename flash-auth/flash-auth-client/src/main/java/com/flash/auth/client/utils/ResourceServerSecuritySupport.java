package com.flash.auth.client.utils;

import com.flash.auth.client.filter.JwtAuthenticationFilter;
import com.flash.auth.client.handler.RestAccessDeniedHandler;
import com.flash.auth.client.handler.RestAuthenticationEntryPoint;
import com.flash.auth.client.properties.SecurityProperties;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * OMS/WMS/Admin 共用的资源服务 SecurityFilterChain 组装逻辑。
 */
public final class ResourceServerSecuritySupport {

    private ResourceServerSecuritySupport() {
    }

    public static void applyJwtResourceServer(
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
    }

    public static void applyPermitAll(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
    }
}
