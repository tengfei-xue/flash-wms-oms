package com.flash.auth.client.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flash.auth.client.filter.InternalRpcSecretFilter;
import com.flash.auth.client.properties.SecurityProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

/**
 * 内网 RPC 哨兵自动装配：凡引入 flash-auth-client 的 Web 服务均自动注册 {@link InternalRpcSecretFilter}
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET) // 仅在Web应用类型为SERVLET时生效
@EnableConfigurationProperties(SecurityProperties.class)
public class InternalRpcAutoConfiguration {

    /**
     * 将内网RPC哨兵过滤器注册为Spring的Bean，用于校验内网RPC请求的密钥
     */
    @Bean
    @ConditionalOnMissingBean(InternalRpcSecretFilter.class) // 保证容器中只有一个实例，避免重复创建。
    public InternalRpcSecretFilter internalRpcSecretFilter(SecurityProperties securityProperties,
                                                           ObjectMapper objectMapper) {
        return new InternalRpcSecretFilter(securityProperties, objectMapper);
    }

    /**
     * 将InternalRpcSecretFilter注册到 Servlet 容器中，并控制它的运行行为。
       FilterRegistrationBean 是 Spring Boot 提供的机制，用来精确控制 Filter 的
     */
    @Bean
    @ConditionalOnMissingBean(name = "internalRpcSecretFilterRegistration") // 如果Spring容器中已经存在internalRpcSecretFilterRegistration Bean，则不重复注册
    public FilterRegistrationBean<InternalRpcSecretFilter> internalRpcSecretFilterRegistration(
            InternalRpcSecretFilter internalRpcSecretFilter) {
        // 实例化FilterRegistrationBean来注册过滤器，可以更灵活地控制过滤器的顺序和URL匹配模式
        FilterRegistrationBean<InternalRpcSecretFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(internalRpcSecretFilter);
        registration.addUrlPatterns("/*");
        // 设置过滤器的执行顺序，值越小优先级越高，这里设置为最高优先级
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        // 设置过滤器的名称
        registration.setName("internalRpcSecretFilter");
        // 返回FilterRegistrationBean，Spring容器会自动将这个Bean注册为过滤器
        return registration;
    }
}
