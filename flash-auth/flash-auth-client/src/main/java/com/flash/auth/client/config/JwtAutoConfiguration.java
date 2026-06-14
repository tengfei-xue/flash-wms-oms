package com.flash.auth.client.config;

import com.flash.auth.client.filter.JwtAuthenticationFilter;
import com.flash.auth.client.handler.RestAccessDeniedHandler;
import com.flash.auth.client.handler.RestAuthenticationEntryPoint;
import com.flash.auth.client.properties.JwtProperties;
import com.flash.auth.client.utils.JwtSupport;
import com.flash.common.core.handler.MyBatisMetaObjectHandler;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * 轻量级身份增强组件：仅注册 JWT 解析与标准安全响应 Bean，不绑架下游 FilterChain
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@AutoConfiguration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public JwtSupport jwtSupport(JwtProperties properties) {
        return new JwtSupport(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public JwtAuthenticationFilter jwtAuthenticationFilter(JwtSupport jwtSupport) {
        return new JwtAuthenticationFilter(jwtSupport);
    }

    @Bean
    @ConditionalOnMissingBean
    public RestAuthenticationEntryPoint restAuthenticationEntryPoint() {
        return new RestAuthenticationEntryPoint();
    }

    @Bean
    @ConditionalOnMissingBean
    public RestAccessDeniedHandler restAccessDeniedHandler() {
        return new RestAccessDeniedHandler();
    }

    @Bean
    @ConditionalOnMissingBean
    public MetaObjectHandler myBatisMetaObjectHandler() {
        // 只有引入了 auth-client 增强包的微服务（如 OMS、WMS），才会正式激活这个基于安全上下文的审计填充器
        return new MyBatisMetaObjectHandler();
    }
}
