package com.flash.auth.controller;

import com.flash.auth.dto.LoginRequest;
import com.flash.auth.dto.TokenResponse;
import com.flash.auth.util.JwtTokenProvider;
import com.flash.common.exception.BusinessException;
import com.flash.common.result.Result;
import com.flash.common.result.ResultCode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@Tag(name = "认证管理", description = "认证管理相关接口")
public class AuthController {

    // 模拟用户名和密码
    private static final String MOCK_USERNAME = "admin";
    private static final String MOCK_PASSWORD = "admin123";

    private final JwtTokenProvider jwtTokenProvider;

    @PostMapping("/login")
    @Operation(summary = "用户登录", description = "使用用户名和密码登录，返回JWT token")
    public Result<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        if (!MOCK_USERNAME.equals(request.getUsername()) || !MOCK_PASSWORD.equals(request.getPassword())) {
            throw new BusinessException(ResultCode.UNAUTHORIZED.getCode(), "用户名或密码错误");
        }
        String token = jwtTokenProvider.generateToken(request.getUsername());
        TokenResponse response = new TokenResponse(token, "Bearer", jwtTokenProvider.getExpirationMs());
        return Result.success(response);
    }

    @GetMapping("/me")
    @Operation(summary = "获取当前用户")
    public Result<String> me(Principal principal) {
        return Result.success(principal.getName());
    }
}
