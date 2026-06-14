package com.flash.auth.client.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT 配置（各微服务通过相同 secret 互信）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@ConfigurationProperties(prefix = "flash.jwt")
public class JwtProperties {

    /**
     * JWT 加密密钥
     */
    private String secret = "flash-wms-oms-jwt-secret-key-2026-must-be-long-enough";
    /**
     * JWT 过期时间（毫秒）
     */
    private long expirationMs = 86_400_000L;
}
