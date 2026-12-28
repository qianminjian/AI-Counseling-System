package com.mindsafe;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mindsafe.ai.memory.RedisChatMemoryRepository;
import com.mindsafe.api.ratelimit.RateLimiter;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.domain.mapper.TocFamilyAccountMapper;
import com.mindsafe.service.auth.LoginLockoutService;
import com.mindsafe.service.auth.TokenBlacklistService;
import com.mindsafe.service.common.CounselingTimeZone;
import com.mindsafe.service.security.FieldEncryptionService;
import com.mindsafe.service.sms.PhoneVerificationService;
import com.mindsafe.service.sms.SmsService;
import com.mindsafe.service.toc.TocAuthService;
import com.mindsafe.service.usage.UsageTimeLimitService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Redis 原子性收口真实 Redis 集成测试（TOC-050）。
 * <p>
 * 验证验证码失败计数原子化（并发不丢更新、第 5 次失败立即废码）、固定窗口限流/使用时长/登录锁定
 * 的 INCR+EXPIRE 单脚本原子 TTL、toC 验证码失败计数 TTL、会话记忆 push+expire 原子 TTL，
 * 以及 refresh token 黑名单 SET NX PX 原子消费（TOC-051）；
 * 通过 {@link AbstractIntegrationTest} 的 CI_DB_URL/CI_REDIS_* 外置服务模式（CI service 或本地隔离实例）运行。
 */
class RedisAtomicityIT extends AbstractIntegrationTest {

    @Autowired private StringRedisTemplate redisTemplate;

    private final List<String> keysToClean = new ArrayList<>();

    @BeforeEach
    void init() {
        TenantContextHolder.clear();
        keysToClean.clear();
    }

    @AfterEach
    void cleanup() {
        TenantContextHolder.clear();
        if (!keysToClean.isEmpty()) {
            redisTemplate.delete(keysToClean);
        }
    }

    private void track(String... keys) {
        keysToClean.addAll(List.of(keys));
    }

    private String nextPhone() {
        return "137" + String.format("%08d", (System.nanoTime() & 0x7fffffff) % 100_000_000);
    }

    @Test
    @DisplayName("TOC-050 真实 Redis：第 5 次验证码错误立即废码（旧实现需第 6 次调用才删除）")
    void phoneVerificationFifthFailureInvalidatesCodeImmediatelyOnRealRedis() {
        SmsService sms = mock(SmsService.class);
        when(sms.sendVerificationCode(anyString(), anyString(), anyString())).thenReturn(true);
        PhoneVerificationService service = new PhoneVerificationService(redisTemplate, sms);
        String phone = nextPhone();
        track("sms:code:" + phone, "sms:cooldown:" + phone, "sms:attempt:" + phone);

        service.sendCode(phone, "家长身份验证");
        String code = redisTemplate.opsForValue().get("sms:code:" + phone);
        assertThat(code).matches("^\\d{6}$");
        String wrong = "000000".equals(code) ? "111111" : "000000";

        for (int i = 0; i < 4; i++) {
            assertThat(service.verifyCode(phone, wrong)).isFalse();
        }
        assertThat(redisTemplate.hasKey("sms:code:" + phone)).isTrue();
        assertThat(redisTemplate.getExpire("sms:attempt:" + phone, TimeUnit.SECONDS))
                .isBetween(1L, 300L);

        assertThat(service.verifyCode(phone, wrong)).isFalse();
        assertThat(redisTemplate.hasKey("sms:code:" + phone)).isFalse();
        assertThat(redisTemplate.hasKey("sms:attempt:" + phone)).isFalse();
        assertThat(service.verifyCode(phone, code)).isFalse();
    }

    @Test
    @DisplayName("TOC-050 真实 Redis：并发错误尝试计数不丢失，达到 5 次即废码（防上限绕过）")
    void phoneVerificationConcurrentWrongAttemptsCannotBypassLimitOnRealRedis() throws Exception {
        SmsService sms = mock(SmsService.class);
        when(sms.sendVerificationCode(anyString(), anyString(), anyString())).thenReturn(true);
        PhoneVerificationService service = new PhoneVerificationService(redisTemplate, sms);
        String phone = nextPhone();
        track("sms:code:" + phone, "sms:cooldown:" + phone, "sms:attempt:" + phone);

        service.sendCode(phone, "家长身份验证");
        String code = redisTemplate.opsForValue().get("sms:code:" + phone);
        assertThat(code).matches("^\\d{6}$");
        String wrong = "000000".equals(code) ? "111111" : "000000";

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger accepted = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        if (!start.await(5, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("start latch timeout");
                        }
                        if (service.verifyCode(phone, wrong)) {
                            accepted.incrementAndGet();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(accepted.get()).isZero();
        assertThat(redisTemplate.hasKey("sms:code:" + phone)).isFalse();
        assertThat(redisTemplate.hasKey("sms:attempt:" + phone)).isFalse();
        assertThat(service.verifyCode(phone, code)).isFalse();
    }

    @Test
    @DisplayName("TOC-050 真实 Redis：RateLimiter 单脚本原子计数+TTL，超限拒绝且键有 TTL")
    void rateLimiterAtomicTtlOnRealRedis() {
        RateLimiter limiter = new RateLimiter(redisTemplate, new SimpleMeterRegistry());
        UUID userId = UUID.randomUUID();
        String userKey = "ratelimit:chat_message:" + userId;
        track(userKey);

        assertThat(limiter.tryAcquire(userId, "chat_message")).isTrue();
        assertThat(redisTemplate.hasKey(userKey)).isTrue();
        assertThat(redisTemplate.getExpire(userKey, TimeUnit.MILLISECONDS)).isBetween(1L, 60_000L);

        for (int i = 0; i < 29; i++) {
            assertThat(limiter.tryAcquire(userId, "chat_message")).isTrue();
        }
        assertThat(limiter.tryAcquire(userId, "chat_message")).isFalse();

        String action = "it_verify_" + UUID.randomUUID().toString().substring(0, 8);
        String clientKey = "it-client-" + UUID.randomUUID();
        String arbitraryKey = "ratelimit:" + action + ":" + clientKey;
        track(arbitraryKey);
        assertThat(limiter.tryAcquire(clientKey, action, 5, Duration.ofMinutes(1))).isTrue();
        assertThat(redisTemplate.hasKey(arbitraryKey)).isTrue();
        assertThat(redisTemplate.getExpire(arbitraryKey, TimeUnit.MILLISECONDS)).isBetween(1L, 60_000L);
        for (int i = 0; i < 4; i++) {
            assertThat(limiter.tryAcquire(clientKey, action, 5, Duration.ofMinutes(1))).isTrue();
        }
        assertThat(limiter.tryAcquire(clientKey, action, 5, Duration.ofMinutes(1))).isFalse();
    }

    @Test
    @DisplayName("TOC-050 真实 Redis：UsageTimeLimitService 单脚本累加并设置 2 天 TTL")
    void usageTimeLimitAtomicTtlOnRealRedis() {
        UsageTimeLimitService service = new UsageTimeLimitService(
                redisTemplate, 30, 300, new SimpleMeterRegistry());
        UUID tenantId = UUID.randomUUID();
        UUID childId = UUID.randomUUID();
        String key = "usage:time:" + tenantId + ":" + childId + ":"
                + CounselingTimeZone.today().format(DateTimeFormatter.BASIC_ISO_DATE);
        track(key);

        service.addUsage(tenantId, childId, 10);
        assertThat(service.getUsedSeconds(tenantId, childId)).isEqualTo(10);
        assertThat(redisTemplate.getExpire(key, TimeUnit.MILLISECONDS))
                .isBetween(1L, Duration.ofDays(2).toMillis());

        service.addUsage(tenantId, childId, 25);
        assertThat(service.getUsedSeconds(tenantId, childId)).isEqualTo(35);
        assertThat(redisTemplate.getExpire(key, TimeUnit.MILLISECONDS))
                .isBetween(1L, Duration.ofDays(2).toMillis());
    }

    @Test
    @DisplayName("TOC-050 真实 Redis：LoginLockoutService 5 次失败锁定，计数键 15 分钟 TTL")
    void loginLockoutAtomicTtlOnRealRedis() {
        LoginLockoutService lockout = new LoginLockoutService(redisTemplate);
        String identifier = "it-lockout-" + UUID.randomUUID();
        String key = "login_fail:" + identifier;
        track(key);

        for (int i = 0; i < 5; i++) {
            lockout.recordFailure(identifier);
        }
        assertThat(redisTemplate.opsForValue().get(key)).isEqualTo("5");
        assertThat(redisTemplate.getExpire(key, TimeUnit.MILLISECONDS))
                .isBetween(1L, Duration.ofMinutes(15).toMillis());
        assertThatThrownBy(() -> lockout.checkLockout(identifier))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("分钟后重试");

        lockout.clearFailures(identifier);
        assertThat(redisTemplate.hasKey(key)).isFalse();
    }

    @Test
    @DisplayName("TOC-050 真实 Redis：toC 验证码失败计数原子 INCR+EXPIRE，attempts 键有 TTL 且 5 次废码")
    void tocAuthWrongCodeAttemptsAtomicTtlOnRealRedis() {
        TocFamilyAccountMapper accountMapper = mock(TocFamilyAccountMapper.class);
        FieldEncryptionService encryptionService = mock(FieldEncryptionService.class);
        when(encryptionService.encrypt(anyString())).thenAnswer(i -> i.getArgument(0));
        when(encryptionService.encryptDeterministic(anyString())).thenAnswer(i -> i.getArgument(0));
        when(encryptionService.decrypt(anyString())).thenAnswer(i -> i.getArgument(0));
        SmsService sms = mock(SmsService.class);
        when(sms.sendVerificationCode(anyString(), anyString(), anyString())).thenReturn(true);
        TocAuthService service = new TocAuthService(accountMapper, redisTemplate, encryptionService, sms);
        Environment env = mock(Environment.class);
        when(env.getProperty("mindsafe.sms.provider", "logging")).thenReturn("logging");
        service.setEnvironment(env);

        String phone = nextPhone();
        String codeKey = "toccode:" + phone;
        String attemptsKey = codeKey + ":attempts";
        track(codeKey, codeKey + ":cd", attemptsKey, "ratelimit:toc:auth:" + phone);

        String code = String.valueOf(service.sendCode(phone).get("code"));
        assertThat(code).matches("^\\d{6}$");
        String wrong = "000000".equals(code) ? "111111" : "000000";

        assertThatThrownBy(() -> service.login(phone, wrong))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("验证码错误或已过期");
        assertThat(redisTemplate.opsForValue().get(attemptsKey)).isEqualTo("1");
        assertThat(redisTemplate.getExpire(attemptsKey, TimeUnit.MILLISECONDS))
                .isBetween(1L, Duration.ofMinutes(5).toMillis());

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> service.login(phone, wrong))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("验证码错误或已过期");
        }
        assertThat(redisTemplate.opsForValue().get(attemptsKey)).isEqualTo("4");

        assertThatThrownBy(() -> service.login(phone, wrong))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("次数过多");
        assertThat(redisTemplate.hasKey(codeKey)).isFalse();
        assertThat(redisTemplate.hasKey(attemptsKey)).isFalse();
    }

    @Test
    @DisplayName("TOC-050 真实 Redis：会话记忆 saveAll/append 原子写并设置 2 小时 TTL")
    void chatMemoryAtomicTtlOnRealRedis() {
        UUID tenantId = UUID.randomUUID();
        TenantContextHolder.set(tenantId);
        try {
            RedisChatMemoryRepository repository = new RedisChatMemoryRepository(redisTemplate, new ObjectMapper());
            String conversationId = UUID.randomUUID().toString();
            String key = "chat:memory:" + tenantId + ":" + conversationId;
            track(key);

            repository.saveAll(conversationId,
                    List.of(new UserMessage("你好"), new AssistantMessage("我在")));
            assertThat(repository.findByConversationId(conversationId)).hasSize(2);
            assertThat(redisTemplate.getExpire(key, TimeUnit.MILLISECONDS))
                    .isBetween(1L, Duration.ofHours(2).toMillis());

            repository.append(conversationId, new UserMessage("再聊聊"));
            assertThat(repository.findByConversationId(conversationId)).hasSize(3);
            assertThat(redisTemplate.getExpire(key, TimeUnit.MILLISECONDS))
                    .isBetween(1L, Duration.ofHours(2).toMillis());

            repository.deleteByConversationId(conversationId);
            assertThat(redisTemplate.hasKey(key)).isFalse();
        } finally {
            TenantContextHolder.clear();
        }
    }

    @Test
    @DisplayName("TOC-051 真实 Redis：refresh token 黑名单 SET NX PX 原子消费，8 线程并发仅 1 个成功")
    void tokenBlacklistConsumeIfActiveAtomicOnRealRedis() throws Exception {
        TokenBlacklistService service = new TokenBlacklistService(redisTemplate);
        String jti = "it-refresh-" + UUID.randomUUID();
        String key = "token:blacklist:jti:" + jti;
        track(key);

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger consumed = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        if (!start.await(5, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("start latch timeout");
                        }
                        if (service.consumeIfActive(jti, 60_000L)) {
                            consumed.incrementAndGet();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(consumed.get()).isEqualTo(1);
        assertThat(service.isBlacklisted(jti)).isTrue();
        assertThat(redisTemplate.getExpire(key, TimeUnit.MILLISECONDS)).isBetween(1L, 60_000L);
        assertThat(service.consumeIfActive(jti, 60_000L)).isFalse();
    }
}
