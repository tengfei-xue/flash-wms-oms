package com.flash.auth.server.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/**
 * 当前用户/令牌校验响应
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@AllArgsConstructor
@Schema(description = "用户资料")
public class UserProfileResponse {

    @Schema(description = "用户 ID")
    private Long userId;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "角色编码列表")
    private List<String> roles;
}
