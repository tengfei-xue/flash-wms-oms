package com.flash.common.api.client.rpc.auth;

import com.flash.common.api.client.config.AuthFeignConfiguration;
import com.flash.common.api.dto.auth.AuthPrincipalResponse;
import com.flash.common.api.dto.auth.InternalTokenValidateRequest;
import com.flash.common.core.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 认证中心内网 RPC 契约（OMS / WMS / 网关 → flash-auth-server）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@FeignClient(
        name = "flash-auth-server",
        contextId = "remoteAuthClient",
        path = "/auth",
        configuration = AuthFeignConfiguration.class)
public interface AuthClient {

    /**
     * 令牌校验与操作人主体透传
     */
    @PostMapping("/rpc/validate")
    Result<AuthPrincipalResponse> validateForInternalRpc(@RequestBody InternalTokenValidateRequest request);
}
