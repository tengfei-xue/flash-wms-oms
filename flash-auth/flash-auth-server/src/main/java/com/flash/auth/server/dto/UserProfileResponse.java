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
@Schema(description = "当前用户资料")
public class UserProfileResponse {

    @Schema(description = "用户 ID")
    private Long userId;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "昵称")
    private String nickname;

    @Schema(description = "手机号")
    private String phone;

    @Schema(description = "角色编码列表（DB 实时快照）")
    private List<String> roles;

    @Schema(description = "权限编码列表（DB 实时快照）")
    private List<String> permissions;
}
