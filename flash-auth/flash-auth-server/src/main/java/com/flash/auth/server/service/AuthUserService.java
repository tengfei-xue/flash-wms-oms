package com.flash.auth.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.auth.server.dto.LoginRequest;
import com.flash.auth.server.dto.TokenResponse;
import com.flash.auth.server.dto.UserProfileResponse;
import com.flash.auth.server.mapper.SysUserMapper;
import com.flash.auth.server.support.LoginAttemptGuard;
import com.flash.common.core.util.ClientIpUtils;
import com.flash.common.api.po.sys.SysUser;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import com.flash.auth.client.utils.JwtSupport;
import com.flash.auth.client.dto.SecurityLoginUser;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 认证用户服务
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class AuthUserService {

    private final SysUserMapper sysUserMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtSupport jwtSupport;
    private final LoginAttemptGuard loginAttemptGuard;
    private final TokenBlacklistService tokenBlacklistService;

    public TokenResponse login(LoginRequest request, HttpServletRequest httpRequest) {
        // 首先对用户名进行trim处理
        String username = request.getUsername().trim();
        // 获取客户端IP
        String clientIp = ClientIpUtils.resolveClientIp(httpRequest);
        // 检查登录尝试，防止暴力破解
        loginAttemptGuard.checkAllowed(username, clientIp);

        SysUser user = sysUserMapper.selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            loginAttemptGuard.onFailure(username, clientIp);
            throw new BusinessException(ResultCode.UNAUTHORIZED.getCode(), "用户名或密码错误");
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new BusinessException(ResultCode.ACCOUNT_DISABLED);
        }

        loginAttemptGuard.onSuccess(username, clientIp);
        List<String> roles = sysUserMapper.selectRoleCodesByUserId(user.getId());
        List<String> permissions = sysUserMapper.selectPermissionCodesByUserId(user.getId());
        String token = jwtSupport.generateToken(user.getId(), user.getUsername(), roles, permissions);
        return new TokenResponse(token, "Bearer", jwtSupport.getExpirationMs(),
                user.getId(), user.getUsername(), roles, permissions, user.getNickname());
    }

    public UserProfileResponse currentUser(SecurityLoginUser loginUser) {
        SysUser user = sysUserMapper.selectById(loginUser.getUserId());
        List<String> roles = sysUserMapper.selectRoleCodesByUserId(loginUser.getUserId());
        List<String> permissions = sysUserMapper.selectPermissionCodesByUserId(loginUser.getUserId());
        return new UserProfileResponse(
                loginUser.getUserId(),
                loginUser.getUsername(),
                user != null ? user.getNickname() : null,
                user != null ? user.getPhone() : null,
                roles,
                permissions);
    }


}
