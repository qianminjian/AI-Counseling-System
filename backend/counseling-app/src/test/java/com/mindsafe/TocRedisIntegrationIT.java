package com.mindsafe;

import com.mindsafe.common.exception.BizException;
import com.mindsafe.domain.entity.TocFamilyAccount;
import com.mindsafe.domain.mapper.TocFamilyAccountMapper;
import com.mindsafe.service.security.FieldEncryptionService;
import com.mindsafe.service.sms.SmsService;
import com.mindsafe.service.toc.TocAuthService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ToC 验证码真实 Redis 集成测试（TOC-INT-002 / DOC-181）。
 * <p>
 * 验证 TOC-UP-028（Redis SETNX 原子冷却键 + 失败释放）与 TOC-UP-033（Lua compare-and-delete
 * 一次性消费）在真实 Redis 上的行为；通过 {@link AbstractIntegrationTest} 的 CI_DB_URL/CI_REDIS_*
 * 外置服务模式（CI service 或本地隔离实例）运行。
 */
class TocRedisIntegrationIT extends AbstractIntegrationTest {

    @Autowired private StringRedisTemplate redisTemplate;

    private TocFamilyAccountMapper accountMapper;
    private FieldEncryptionService encryptionService;
    private SmsService smsService;
    private TocAuthService service;
    private String phone;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        accountMapper = mock(TocFamilyAccountMapper.class);
        encryptionService = mock(FieldEncryptionService.class);
        when(encryptionService.encrypt(anyString())).thenAnswer(i -> i.getArgument(0));
        when(encryptionService.encryptDeterministic(anyString())).thenAnswer(i -> i.getArgument(0));
        when(encryptionService.decrypt(anyString())).thenAnswer(i -> i.getArgument(0));
        smsService = mock(SmsService.class);
        when(smsService.sendVerificationCode(anyString(), anyString(), anyString())).thenReturn(true);
        service = new TocAuthService(accountMapper, redisTemplate, encryptionService, smsService);
        Environment env = mock(Environment.class);
        when(env.getProperty("mindsafe.sms.provider", "logging")).thenReturn("logging");
        service.setEnvironment(env);
        phone = "139" + String.format("%08d", (System.nanoTime() & 0x7fffffff) % 100_000_000);
        cleanupKeys();
    }

    @AfterEach
    void tearDown() {
        cleanupKeys();
    }

    private void cleanupKeys() {
        redisTemplate.delete(List.of(
                "toccode:" + phone,
                "toccode:" + phone + ":cd",
                "toccode:" + phone + ":attempts",
                "ratelimit:toc:auth:" + phone));
    }

    @Test
    @DisplayName("TOC-UP-028 真实 Redis：冷却键原子抢占；发送失败释放冷却键后可立即重试")
    void sendCodeCooldownReserveAndReleaseOnRealRedis() {
        when(smsService.sendVerificationCode(anyString(), anyString(), anyString())).thenReturn(false);
        assertThatThrownBy(() -> service.sendCode(phone))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("短信发送失败");
        assertThat(redisTemplate.hasKey("toccode:" + phone + ":cd")).isFalse();

        clearInvocations(smsService);
        when(smsService.sendVerificationCode(anyString(), anyString(), anyString())).thenReturn(true);
        var result = service.sendCode(phone);
        String code = String.valueOf(result.get("code"));
        assertThat(code).matches("^\\d{6}$");
        assertThat(redisTemplate.hasKey("toccode:" + phone)).isTrue();
        assertThat(redisTemplate.hasKey("toccode:" + phone + ":cd")).isTrue();
        assertThat(redisTemplate.getExpire("toccode:" + phone + ":cd", TimeUnit.SECONDS)).isBetween(1L, 60L);
        verify(smsService, times(1)).sendVerificationCode(anyString(), anyString(), anyString());

        assertThatThrownBy(() -> service.sendCode(phone))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("60 秒");
        verify(smsService, times(1)).sendVerificationCode(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("TOC-UP-033 真实 Redis：同一验证码并发登录仅一个成功，Lua compare-and-delete 原子消费")
    void verifyCodeConcurrentReplayOnlyOnceOnRealRedis() throws Exception {
        String code = String.valueOf(service.sendCode(phone).get("code"));
        TocFamilyAccount account = new TocFamilyAccount();
        account.setFamilyAccountId(java.util.UUID.randomUUID());
        account.setPhone(phone);
        account.setStatus(TocFamilyAccount.STATUS_ACTIVE);
        when(accountMapper.selectOne(any())).thenReturn(account);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger failure = new AtomicInteger();
        try {
            Future<?> f1 = pool.submit(() -> attemptLogin(code, ready, start, success, failure));
            Future<?> f2 = pool.submit(() -> attemptLogin(code, ready, start, success, failure));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            f1.get(10, TimeUnit.SECONDS);
            f2.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(success.get()).isEqualTo(1);
        assertThat(failure.get()).isEqualTo(1);
        assertThat(redisTemplate.hasKey("toccode:" + phone)).isFalse();
        assertThat(redisTemplate.hasKey("toccode:" + phone + ":attempts")).isFalse();
    }

    private void attemptLogin(String code, CountDownLatch ready, CountDownLatch start,
                              AtomicInteger success, AtomicInteger failure) {
        ready.countDown();
        try {
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("start latch timeout");
            }
            service.login(phone, code);
            success.incrementAndGet();
        } catch (BizException e) {
            failure.incrementAndGet();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("TOC-UP-043 真实 Redis：限流 INCR+EXPIRE Lua 原子，超 10 次每分钟拒绝且计数键有 TTL")
    void rateLimitAtomicTtlOnRealRedis() {
        BizException last = null;
        for (int i = 0; i < 11; i++) {
            try {
                service.sendCode(phone);
            } catch (BizException e) {
                last = e;
            }
        }
        assertThat(last).isNotNull();
        assertThat(last.getMessage()).contains("操作过于频繁");
        assertThat(redisTemplate.hasKey("ratelimit:toc:auth:" + phone)).isTrue();
        Long ttl = redisTemplate.getExpire("ratelimit:toc:auth:" + phone, TimeUnit.SECONDS);
        assertThat(ttl).isBetween(1L, 60L);
        verify(smsService, times(1)).sendVerificationCode(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("TOC-UP-028 真实 Redis：并发发送验证码仅一次触达短信，其余被 60s 冷却拒绝")
    void sendCodeConcurrentOnlyOneSmsOnRealRedis() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        try {
            for (int i = 0; i < 2; i++) {
                pool.submit(() -> {
                    ready.countDown();
                    try {
                        if (!start.await(5, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("start latch timeout");
                        }
                        service.sendCode(phone);
                        success.incrementAndGet();
                    } catch (BizException e) {
                        rejected.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                });
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (success.get() + rejected.get() < 2 && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(success.get()).isEqualTo(1);
        assertThat(rejected.get()).isEqualTo(1);
        verify(smsService, times(1)).sendVerificationCode(anyString(), anyString(), anyString());
        verify(accountMapper, never()).selectOne(any());
    }
}
