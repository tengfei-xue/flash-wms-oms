package com.flash.auth.server.support;

import com.flash.auth.server.config.AuthProperties;
import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;

/**
 * 基于 Redis 的分布式登录防刷守卫（username + IP 联合维度）
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
public class LoginAttemptGuard {
    //登录失败缓存键
    private static final String FAIL_KEY_PREFIX = "auth:fail:user_ip:";
    //登录锁定缓存键
    private static final String LOCK_KEY_PREFIX = "auth:lock:user_ip:";

    private final AuthProperties authProperties;
    private final StringRedisTemplate stringRedisTemplate;

    /**
     *  检查登录是否被锁定
     */
    public void checkAllowed(String username, String clientIp) {
        String lockKey = buildLockKey(username, clientIp);
        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(lockKey))) {
            throw new BusinessException(ResultCode.LOGIN_LOCKED);
        }
    }

    /**
     *  登录失败
     */
    public void onFailure(String username, String clientIp) {
        String failKey = buildFailKey(username, clientIp);
        // ① 累加失败次数
        Long count = stringRedisTemplate.opsForValue().increment(failKey);
        // ② 如果是第一次失败，则设置登录失败缓存键的过期时间
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(failKey, lockWindowDuration());
        }
        // ③ 如果失败次数达到阈值，则锁定登录并删除登录失败缓存键
        if (count != null && count >= authProperties.getMaxFailAttempts()) {
            stringRedisTemplate.opsForValue().set(
                    buildLockKey(username, clientIp),
                    "1",
                    Duration.ofMinutes(authProperties.getLockMinutes()));
            stringRedisTemplate.delete(failKey);
        }
    }
    /**
     *  登录成功
     */

    public void onSuccess(String username, String clientIp) {
        stringRedisTemplate.delete(buildFailKey(username, clientIp));
        stringRedisTemplate.delete(buildLockKey(username, clientIp));
    }
    /**
     *  构建登录失败缓存键
     */

    private String buildFailKey(String username, String clientIp) {
        return FAIL_KEY_PREFIX + normalizeUsername(username) + ":" + normalizeIp(clientIp);
    }
    /**
     *  构建登录锁定缓存键
     */
    private String buildLockKey(String username, String clientIp) {
        return LOCK_KEY_PREFIX + normalizeUsername(username) + ":" + normalizeIp(clientIp);
    }
    /**
     *  规范化用户名
     */
    private String normalizeUsername(String username) {
        return StringUtils.hasText(username) ? username.trim() : "unknown";
    }
    /**
     *  规范化IP地址
     */
    private String normalizeIp(String clientIp) {
        return StringUtils.hasText(clientIp) ? clientIp.trim() : "unknown";
    }

    /**
     *  获取登录锁定窗口时间
     */
    private Duration lockWindowDuration() {
        return Duration.ofMinutes(Math.max(authProperties.getLockMinutes(), 1) * 2L);
    }
}
