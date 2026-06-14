package com.flash.common.api.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 微服务内网 RPC 鉴权透传响应：下游服务据此重建 SecurityContext / 审计上下文
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "内网 RPC 鉴权主体透传响应")
public class AuthPrincipalResponse implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "用户 ID")
    private Long userId;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "角色编码列表（实时 DB 快照）")
    private List<String> roles;

    @Schema(description = "令牌剩余有效秒数")
    private long remainingTtlSeconds;

    @Schema(description = "账号是否处于启用状态")
    private boolean accountActive;
}
