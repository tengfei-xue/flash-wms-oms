package com.flash.auth.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * JWT工具类
 */

@Component
public class JwtTokenProvider {

    private final SecretKey secretKey;

    @Getter
    private final long expirationMs;

    /**
     * 构造函数
     *
     * @param secret     密钥
     * @param expirationMs 过期时间
     */
    public JwtTokenProvider(
            @Value("${flash.jwt.secret}") String secret,
            @Value("${flash.jwt.expiration-ms}") long expirationMs) {
        // 这里使用HMAC-SHA算法生成密钥，密钥长度为256位
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    /**
     * 生成Token
     *
     * @param username 用户名
     * @return Token
     */
    public String generateToken(String username) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);
        // 创建JWT
        return Jwts.builder()
                // 设置JWT的主体为用户名
                .subject(username)
                // 设置JWT的签发时间为当前时间
                .issuedAt(now)
                // 设置JWT的过期时间为当前时间加上过期时间
                .expiration(expiry)
                // 使用HMAC-SHA算法和密钥进行签名
                .signWith(secretKey)
                .compact();
    }

    /**
     * 从Token中获取用户名
     *
     * @param token Token
     * @return 用户名
     */
    public String getUsername(String token) {
        return parseClaims(token).getSubject();
    }

    /**
     * 验证Token
     *
     * @param token Token
     * @return 是否验证通过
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
     * 解析Token
     *
     * @param token Token
     * @return Claims
     */
    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
