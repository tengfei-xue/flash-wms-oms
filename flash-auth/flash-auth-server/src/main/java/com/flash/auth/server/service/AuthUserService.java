package com.flash.auth.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.flash.auth.server.dto.LoginRequest;
import com.flash.auth.server.dto.TokenResponse;
import com.flash.auth.server.dto.UserProfileResponse;
import com.flash.auth.server.mapper.SysUserMapper;
import com.flash.auth.server.support.LoginAttemptGuard;
import com.flash.common.api.dto.auth.AuthPrincipalResponse;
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
        String token = jwtSupport.generateToken(user.getId(), user.getUsername(), roles);
        return new TokenResponse(token, "Bearer", jwtSupport.getExpirationMs(),
                user.getId(), user.getUsername(), roles, user.getNickname());
    }

    public UserProfileResponse currentUser(SecurityLoginUser loginUser) {
        return new UserProfileResponse(
                loginUser.getUserId(),
                loginUser.getUsername(),
                loginUser.getRoles());
    }

    /**
     * 微服务内网 RPC 鉴权：JWT 签名校验 + 黑名单 + 账号实时状态 + 角色 DB 快照透传
     */
    public AuthPrincipalResponse validateTokenForInternalRpc(String accessToken) {
        String token = accessToken.trim();
        // 验证令牌是否合法
        jwtSupport.requireValidToken(token);
        // 检查令牌是否在黑名单中
        if (tokenBlacklistService.isRevoked(token)) {
            // 如果令牌在黑名单中，则抛出异常
            throw new BusinessException(ResultCode.TOKEN_INVALID.getCode(), "令牌已注销");
        }

        // 解析令牌中的用户信息
        SecurityLoginUser loginUser = jwtSupport.parseLoginUser(token);
        // 根据用户ID查询用户信息
        SysUser user = sysUserMapper.selectById(loginUser.getUserId());
        boolean accountActive = user != null && user.getStatus() != null && user.getStatus() == 1;
        if (!accountActive) {
            throw new BusinessException(ResultCode.ACCOUNT_DISABLED);
        }

        List<String> roles = sysUserMapper.selectRoleCodesByUserId(loginUser.getUserId());
        long remainingTtlSeconds = jwtSupport.getRemainingTtlSeconds(token);

        return new AuthPrincipalResponse(
                loginUser.getUserId(),
                loginUser.getUsername(),
                roles,
                remainingTtlSeconds,
                true);
    }
}
