package com.flash.auth.server.service;

import com.flash.auth.client.constant.AuthConstants;
import com.flash.auth.client.utils.JwtSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.concurrent.TimeUnit;

/**
 * JWT 注销黑名单服务
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class TokenBlacklistService {

    private final StringRedisTemplate redisTemplate;
    private final JwtSupport jwtSupport;

    public void revoke(String token) {
        if (!StringUtils.hasText(token)) {
            return;
        }
        String normalized = token.trim();
        long ttlSeconds = jwtSupport.getRemainingTtlSeconds(normalized);
        if (ttlSeconds > 0) {
            redisTemplate.opsForValue().set(
                    AuthConstants.TOKEN_BLACKLIST_KEY_PREFIX + normalized,
                    "revoked",
                    ttlSeconds,
                    TimeUnit.SECONDS);
        }
    }

    public boolean isRevoked(String token) {
        if (!StringUtils.hasText(token)) {
            return false;
        }
        return Boolean.TRUE.equals(
                redisTemplate.hasKey(AuthConstants.TOKEN_BLACKLIST_KEY_PREFIX + token.trim()));
    }
}
