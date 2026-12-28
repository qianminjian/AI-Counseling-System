package com.mindsafe.service.auth;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * Token 黑名单服务（登出后使 token 立即失效）
 * <p>
 * 原理：将已登出 token 的 JWT ID（jti）存入 Redis，TTL = token 剩余有效期。
 * JwtAuthenticationFilter 每次请求检查黑名单。
 * <p>
 * AUDIT-P1-13：黑名单粒度由完整 token 改为 jti（key 更短、不泄露 token 明文）。
 */
@Service
public class TokenBlacklistService {

    private static final String BLACKLIST_PREFIX = "token:blacklist:jti:";

    private final StringRedisTemplate redisTemplate;

    public TokenBlacklistService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 将 token 的 jti 加入黑名单
     *
     * @param tokenId     JWT ID（jti）
     * @param remainingMs 剩余有效毫秒数（到期后自动清除）
     */
    public void blacklist(String tokenId, long remainingMs) {
        if (remainingMs <= 0) return; // 已过期，无需拉黑
        redisTemplate.opsForValue().set(
                BLACKLIST_PREFIX + tokenId,
                "1",
                remainingMs,
                TimeUnit.MILLISECONDS
        );
    }

    /**
     * 检查 jti 是否在黑名单中
     */
    public boolean isBlacklisted(String tokenId) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(BLACKLIST_PREFIX + tokenId));
    }

    /**
     * TOC-051：原子消费 jti（refresh token 轮换防并发重放）。
     * <p>
     * 使用 Redis {@code SET key 1 NX PX remainingMs}：仅当该 jti 尚未被消费/拉黑时写入并返回 true。
     * 并发使用同一 refresh token 时只有一个请求返回 true，其余返回 false（视为已失效）。
     * Redis 异常/空结果按消费失败处理（fail-closed）。
     */
    public boolean consumeIfActive(String tokenId, long remainingMs) {
        if (remainingMs <= 0) {
            return false;
        }
        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(
                BLACKLIST_PREFIX + tokenId,
                "1",
                remainingMs,
                TimeUnit.MILLISECONDS
        );
        return Boolean.TRUE.equals(acquired);
    }
}
