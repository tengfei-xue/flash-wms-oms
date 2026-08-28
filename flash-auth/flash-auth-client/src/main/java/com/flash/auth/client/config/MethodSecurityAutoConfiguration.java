package com.flash.auth.client.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

/**
 * 启用 {@code @PreAuthorize} / {@code @PostAuthorize} 等方法级鉴权。
 */
@AutoConfiguration
@EnableMethodSecurity
public class MethodSecurityAutoConfiguration {
}
