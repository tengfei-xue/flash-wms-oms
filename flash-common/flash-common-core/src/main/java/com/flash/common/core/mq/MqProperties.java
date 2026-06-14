package com.flash.common.core.mq;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MQ 审计身份透传开关
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@ConfigurationProperties(prefix = "flash.mq.audit")
public class MqProperties {

    /**
     * 是否启用 MQ 审计身份自动缝合（生产环境默认开启）
     */
    private boolean enabled = true;
}
