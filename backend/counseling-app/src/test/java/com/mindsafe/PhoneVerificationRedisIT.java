package com.mindsafe;

import com.mindsafe.common.exception.BizException;
import com.mindsafe.service.sms.PhoneVerificationService;
import com.mindsafe.service.sms.SmsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 手机验证码真实 Redis 集成测试（TOC-049）。
 * <p>
 * 验证 toB `PhoneVerificationService` 的 Redis SETNX 原子冷却键抢占 + 失败释放，
 * 以及 Lua compare-and-delete 一次性消费在真实 Redis 上的行为；通过
 * {@link AbstractIntegrationTest} 的 CI_REDIS_* 外置服务模式运行（CI service 或本地隔离实例）。
 */
class PhoneVerificationRedisIT extends AbstractIntegrationTest {

    @Autowired private StringRedisTemplate redisTemplate;

    private SmsService smsService;
    private PhoneVerificationService service;
    private String phone;

    @BeforeEach
    void setUp() {
        smsService = mock(SmsService.class);
        when(smsService.sendVerificationCode(anyString(), anyString(), anyString())).thenReturn(true);
        service = new PhoneVerificationService(redisTemplate, smsService);
        phone = "137" + String.format("%08d", (System.nanoTime() & 0x7fffffff) % 100_000_000);
        cleanupKeys();
    }

    @AfterEach
    void tearDown() {
        cleanupKeys();
    }

    private void cleanupKeys() {
        redisTemplate.delete(List.of(
                "sms:code:" + phone,
                "sms:cooldown:" + phone,
                "sms:attempt:" + phone));
    }

    @Test
    @DisplayName("TOC-049 真实 Redis：并发发送验证码仅一次触达短信，其余被 60s 冷却拒绝")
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
                        service.sendCode(phone, "家长身份验证");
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
        assertThat(redisTemplate.hasKey("sms:code:" + phone)).isTrue();
        assertThat(redisTemplate.hasKey("sms:cooldown:" + phone)).isTrue();
        assertThat(redisTemplate.getExpire("sms:cooldown:" + phone, TimeUnit.SECONDS)).isBetween(1L, 60L);
    }

    @Test
    @DisplayName("TOC-049 真实 Redis：发送失败释放已抢占冷却键可立即重试，成功后 60s 冷却生效")
    void sendCodeFailureReleasesCooldownAndRetryWorksOnRealRedis() {
        when(smsService.sendVerificationCode(anyString(), anyString(), anyString())).thenReturn(false);
        assertThatThrownBy(() -> service.sendCode(phone, "家长身份验证"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("短信发送失败");
        assertThat(redisTemplate.hasKey("sms:cooldown:" + phone)).isFalse();
        assertThat(redisTemplate.hasKey("sms:code:" + phone)).isFalse();

        clearInvocations(smsService);
        when(smsService.sendVerificationCode(anyString(), anyString(), anyString())).thenReturn(true);
        service.sendCode(phone, "家长身份验证");
        String code = redisTemplate.opsForValue().get("sms:code:" + phone);
        assertThat(code).matches("^\\d{6}$");
        assertThat(redisTemplate.hasKey("sms:cooldown:" + phone)).isTrue();
        verify(smsService, times(1)).sendVerificationCode(anyString(), anyString(), anyString());

        assertThatThrownBy(() -> service.sendCode(phone, "家长身份验证"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("60 秒");
        verify(smsService, times(1)).sendVerificationCode(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("TOC-049 真实 Redis：同一验证码并发校验仅一个成功，Lua compare-and-delete 原子消费")
    void verifyCodeConcurrentReplayOnlyOnceOnRealRedis() throws Exception {
        service.sendCode(phone, "家长身份验证");
        String code = redisTemplate.opsForValue().get("sms:code:" + phone);
        assertThat(code).matches("^\\d{6}$");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger failure = new AtomicInteger();
        try {
            Future<?> f1 = pool.submit(() -> attemptVerify(code, ready, start, success, failure));
            Future<?> f2 = pool.submit(() -> attemptVerify(code, ready, start, success, failure));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            f1.get(10, TimeUnit.SECONDS);
            f2.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(success.get()).isEqualTo(1);
        assertThat(failure.get()).isEqualTo(1);
        assertThat(redisTemplate.hasKey("sms:code:" + phone)).isFalse();
        assertThat(redisTemplate.hasKey("sms:attempt:" + phone)).isFalse();
    }

    private void attemptVerify(String code, CountDownLatch ready, CountDownLatch start,
                               AtomicInteger success, AtomicInteger failure) {
        ready.countDown();
        try {
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("start latch timeout");
            }
            if (service.verifyCode(phone, code)) {
                success.incrementAndGet();
            } else {
                failure.incrementAndGet();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
