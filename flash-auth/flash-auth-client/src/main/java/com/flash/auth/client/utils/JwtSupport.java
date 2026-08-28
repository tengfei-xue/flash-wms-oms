package com.flash.auth.client.utils;

import com.flash.auth.client.constant.AuthConstants;
import com.flash.auth.client.properties.JwtProperties;
import com.flash.auth.client.dto.SecurityLoginUser;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SignatureException;
import lombok.Getter;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * JWT 签发与校验（认证中心与各资源服务统一实现）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
public class JwtSupport {

    private final SecretKey secretKey;

    @Getter
    private final long expirationMs;

    public JwtSupport(JwtProperties properties) {
        String secret = properties.getSecret();
        if (secret == null || secret.length() < 32) {
            throw new IllegalArgumentException("flash.jwt.secret 长度至少 32 字符");
        }
        // 使用 Hmac-SHA 算法对配置的密钥进行加密处理
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = properties.getExpirationMs();
    }

    /**
     * 生成 JWT
     */
    public String generateToken(Long userId, String username, List<String> roles, List<String> permissions) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);
        String rolesClaim = roles == null ? "" : String.join(",", roles);
        String permsClaim = permissions == null ? "" : String.join(",", permissions);
        return Jwts.builder()
                .subject(username)
                .claim(AuthConstants.CLAIM_USER_ID, userId)
                .claim(AuthConstants.CLAIM_ROLES, rolesClaim)
                .claim(AuthConstants.CLAIM_PERMISSIONS, permsClaim)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(secretKey)
                .compact();
    }

    public String generateToken(Long userId, String username, List<String> roles) {
        return generateToken(userId, username, roles, List.of());
    }

    /**
     * 解析 JWT 为登录用户信息
     */
    public SecurityLoginUser parseLoginUser(String token) {
        Claims claims = parseClaims(token);
        Long userId = claims.get(AuthConstants.CLAIM_USER_ID, Long.class);
        String username = claims.getSubject();
        String rolesRaw = claims.get(AuthConstants.CLAIM_ROLES, String.class);
        String permsRaw = claims.get(AuthConstants.CLAIM_PERMISSIONS, String.class);
        List<String> roles = parseCsvClaim(rolesRaw);
        List<String> permissions = parseCsvClaim(permsRaw);
        return new SecurityLoginUser(userId, username, roles, permissions, true);
    }

    private static List<String> parseCsvClaim(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    /**
     * 验证 JWT 是否有效
     */
    public boolean validateToken(String token) {
        try {
            parseClaims(token);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     *  需要验证的 JWT
     */
    public void requireValidToken(String token) {
        try {
            parseClaims(token);
        } catch (ExpiredJwtException e) {
            throw new BusinessException(ResultCode.TOKEN_EXPIRED);
        } catch (SignatureException e) {
            throw new BusinessException(ResultCode.TOKEN_INVALID);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.TOKEN_INVALID.getCode(), "令牌无效");
        }
    }

    /**
     *  获取 JWT 剩余有效期（秒）
     */
    public long getRemainingTtlSeconds(String token) {
        Claims claims = parseClaims(token);
        Date expiration = claims.getExpiration();
        if (expiration == null) {
            return expirationMs / 1000;
        }
        long remainingMs = expiration.getTime() - System.currentTimeMillis();
        return Math.max(remainingMs / 1000, 0);
    }

    /**
     * 解析 JWT 令牌
     */
    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
