package com.flash.auth.server.controller;

import com.flash.auth.server.dto.LoginRequest;
import com.flash.auth.server.dto.TokenResponse;
import com.flash.auth.server.dto.UserProfileResponse;
import com.flash.auth.server.service.AuthUserService;
import com.flash.auth.server.service.TokenBlacklistService;
import com.flash.auth.client.constant.AuthConstants;
import com.flash.auth.client.dto.SecurityLoginUser;
import com.flash.auth.client.properties.SecurityProperties;
import com.flash.common.api.dto.auth.InternalTokenValidateRequest;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.Result;
import com.flash.common.core.result.ResultCode;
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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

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
    private final SecurityProperties securityProperties;

    @PostMapping("/login")
    @Operation(summary = "用户登录", description = "校验 sys_user，username+IP 防爆破，返回 JWT")
    public Result<TokenResponse> login(@Valid @RequestBody LoginRequest request,
                                       HttpServletRequest httpRequest) {
        return Result.success(authUserService.login(request, httpRequest));
    }

    @PostMapping("/logout")
    @Operation(summary = "注销登录", description = "将当前 Token 写入 Redis 黑名单直至自然过期")
    public Result<String> logout(HttpServletRequest request) {
        String token = resolveAccessToken(request);
        if (!StringUtils.hasText(token)) {
            return Result.success("当前未登录");
        }
        tokenBlacklistService.revoke(token);
        return Result.success("退出登录成功");
    }

    @GetMapping("/me")
    @Operation(summary = "当前登录用户", description = "返回 DB 实时角色/权限快照，供前端菜单与按钮鉴权")
    public Result<UserProfileResponse> me(@AuthenticationPrincipal SecurityLoginUser loginUser) {
        return Result.success(authUserService.currentUser(loginUser));
    }

    /**
     * 直连：Authorization Bearer；经网关：X-Flash-Access-Token（网关会剥离 Authorization）。
     */
    private static String resolveAccessToken(HttpServletRequest request) {
        String authHeader = request.getHeader(AuthConstants.HEADER_AUTHORIZATION);
        if (StringUtils.hasText(authHeader) && authHeader.startsWith(AuthConstants.BEARER_PREFIX)) {
            return authHeader.substring(AuthConstants.BEARER_PREFIX.length()).trim();
        }
        String forwarded = request.getHeader(AuthConstants.HEADER_ACCESS_TOKEN);
        return StringUtils.hasText(forwarded) ? forwarded.trim() : null;
    }
}
