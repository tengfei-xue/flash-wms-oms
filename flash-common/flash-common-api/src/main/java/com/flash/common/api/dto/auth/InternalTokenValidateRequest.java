package com.flash.common.api.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serializable;

/**
 * 微服务内网 RPC 令牌校验请求（OMS / WMS / 网关 → Auth）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@Schema(description = "内网 RPC 令牌校验请求")
public class InternalTokenValidateRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotBlank(message = "accessToken 不能为空")
    @Schema(description = "待校验的用户 JWT", example = "eyJhbGciOiJIUzI1NiJ9...")
    private String accessToken;
}
