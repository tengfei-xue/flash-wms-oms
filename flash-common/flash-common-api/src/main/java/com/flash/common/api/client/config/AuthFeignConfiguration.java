package com.flash.common.api.client.config;

import com.flash.common.api.client.constant.InternalRpcConstants;
import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;

/**
 * Auth 内网 RPC Feign 拦截器：自动注入内网共享密钥请求头
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public class AuthFeignConfiguration {

    @Bean
    public RequestInterceptor internalRpcSecretRequestInterceptor(
            @Value("${flash.security.internal-secret:flash-internal-rpc-shared-secret-2026-key}") String internalRpcSecret) {
        return template -> {
            if (StringUtils.hasText(internalRpcSecret)) {
                template.header(InternalRpcConstants.HEADER_INTERNAL_RPC_SECRET, internalRpcSecret);
            }
        };
    }
}
