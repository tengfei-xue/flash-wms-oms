package com.flash.auth.server.controller;

import com.flash.auth.server.dto.LoginRequest;
import com.flash.auth.server.dto.TokenResponse;
import com.flash.auth.server.dto.UserProfileResponse;
import com.flash.auth.server.service.AuthUserService;
import com.flash.auth.server.service.TokenBlacklistService;
import com.flash.auth.client.constant.AuthConstants;
import com.flash.auth.client.dto.SecurityLoginUser;
import com.flash.common.api.dto.auth.AuthPrincipalResponse;
import com.flash.common.api.dto.auth.InternalTokenValidateRequest;
import com.flash.common.core.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证中心接口
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@Tag(name = "认证管理", description = "登录、内网 RPC 鉴权、注销、当前用户")
public class AuthController {

    private final AuthUserService authUserService;
    private final TokenBlacklistService tokenBlacklistService;

    @PostMapping("/login")
    @Operation(summary = "用户登录", description = "校验 sys_user，username+IP 防爆破，返回 JWT")
    public Result<TokenResponse> login(@Valid @RequestBody LoginRequest request,
                                       HttpServletRequest httpRequest) {
        return Result.success(authUserService.login(request, httpRequest));
    }

    @PostMapping("/logout")
    @Operation(summary = "注销登录", description = "将当前 Token 写入 Redis 黑名单直至自然过期")
    public Result<String> logout(HttpServletRequest request) {
        // 获取请求头中的 Token
        String bearerToken = request.getHeader(AuthConstants.HEADER_AUTHORIZATION);
        if (!StringUtils.hasText(bearerToken) || !bearerToken.startsWith(AuthConstants.BEARER_PREFIX)) {
            return Result.success("当前未登录");
        }
        String token = bearerToken.substring(AuthConstants.BEARER_PREFIX.length());
        tokenBlacklistService.revoke(token);
        return Result.success("注销成功，当前终端状态已清除");
    }

    @GetMapping("/me")
    @Operation(summary = "当前登录用户")
    public Result<UserProfileResponse> me(@AuthenticationPrincipal SecurityLoginUser loginUser) {
        return Result.success(authUserService.currentUser(loginUser));
    }

    @PostMapping("/rpc/validate")
    @Operation(
            summary = "微服务内网 RPC 鉴权与主体透传",
            description = "OMS/WMS/网关内网专用。请求头必传 "
                    + AuthConstants.HEADER_INTERNAL_RPC_SECRET
                    + "，Body 传 accessToken。执行签名校验、黑名单、账号状态、角色 DB 快照后返回透传主体。")
    public Result<AuthPrincipalResponse> validateForInternalRpc(
            @Valid @RequestBody InternalTokenValidateRequest request) {
        return Result.success(authUserService.validateTokenForInternalRpc(request.getAccessToken()));
    }
}
