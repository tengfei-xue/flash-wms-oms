package com.flash.auth.client.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 *  JWT 防护开关
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@ConfigurationProperties(prefix = "flash.security")
public class SecurityProperties {

    /**
     * 是否启用 JWT 防护,默认关闭
     */
    private boolean enabled = false;

    /**
     * 免认证 URL 列表
     */
    private List<String> permitUrls = new ArrayList<>(List.of("/actuator/health"));

    /**
     * 微服务内网 RPC 共享密钥
     */
    private String internalSecret = "flash-internal-rpc-shared-secret-2026-key";

    /**
     * 是否为资源服务自动装配 SecurityFilterChain（OMS/WMS/Admin 默认 true；auth-server 设为 false）
     */
    private boolean resourceServerAutoConfigure = true;
}
