package com.flash.auth.server.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 认证中心业务配置
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@ConfigurationProperties(prefix = "flash.auth")
public class AuthProperties {

    /** 连续失败多少次后锁定 */
    private int maxFailAttempts = 5;

    /** 锁定时长（分钟） */
    private int lockMinutes = 5;
}
