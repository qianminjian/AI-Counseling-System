package com.mindsafe.service.sms;

import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PhoneVerificationService 发送时序单测（P2-3：先发短信成功再写 Redis，失败不占冷却键）。
 * <p>
 * 契约：
 * - 短信发送失败 → 抛 INTERNAL_ERROR，且不写 codeKey/cooldownKey/attemptKey（消除“冷却占位假死窗口”）
 * - 短信发送成功 → 先 sendVerificationCode 后写 Redis，验证码 TTL/冷却时长与语义不变
 * - 冷却期内 → 拒绝发送
 */
@ExtendWith(MockitoExtension.class)
class PhoneVerificationServiceTest {

    @Mock private StringRedisTemplate redisTemplate;
    @Mock private SmsService smsService;
    @Mock private ValueOperations<String, String> valueOps;

    private PhoneVerificationService service;

    @BeforeEach
    void setUp() {
        // lenient：冷却拒绝/非法手机号用例不触及 opsForValue（strict 模式显式声明，同 TeacherStatsPerformanceTest 先例）
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        service = new PhoneVerificationService(redisTemplate, smsService);
    }

    @Test
    @DisplayName("发送失败：抛异常且释放冷却键、不写验证码（失败不占冷却键，TOC-049）")
    void sendCode_failure_doesNotWriteRedis() {
        when(valueOps.setIfAbsent(eq("sms:cooldown:13812347890"), eq("1"), eq(60L), eq(TimeUnit.SECONDS)))
                .thenReturn(true);
        when(smsService.sendVerificationCode(eq("13812347890"), anyString(), eq("家长身份验证")))
                .thenReturn(false);

        assertThatThrownBy(() -> service.sendCode("13812347890", "家长身份验证"))
                .isExactlyInstanceOf(BizException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.INTERNAL_ERROR.code());

        verify(redisTemplate).delete("sms:cooldown:13812347890");
        verify(redisTemplate, never()).execute(any(), anyList(), any(Object[].class));
    }

    @Test
    @DisplayName("发送成功：先原子抢占冷却键再发短信，再写验证码（TOC-049）")
    void sendCode_success_sendBeforeWrite() {
        when(valueOps.setIfAbsent(eq("sms:cooldown:13812347890"), eq("1"), eq(60L), eq(TimeUnit.SECONDS)))
                .thenReturn(true);
        when(smsService.sendVerificationCode(eq("13812347890"), anyString(), eq("家长身份验证")))
                .thenReturn(true);

        service.sendCode("13812347890", "家长身份验证");

        InOrder inOrder = inOrder(valueOps, smsService, redisTemplate);
        inOrder.verify(valueOps).setIfAbsent(eq("sms:cooldown:13812347890"), eq("1"), eq(60L), eq(TimeUnit.SECONDS));
        inOrder.verify(smsService).sendVerificationCode(eq("13812347890"), anyString(), eq("家长身份验证"));
        inOrder.verify(redisTemplate).execute(any(),
                eq(List.of("sms:code:13812347890", "sms:attempt:13812347890")), anyString(), eq("300"));
    }

    @Test
    @DisplayName("冷却期内：setIfAbsent 抢占失败拒绝发送（60 秒冷却语义不变）")
    void sendCode_inCooldown_rejected() {
        when(valueOps.setIfAbsent(eq("sms:cooldown:13812347890"), eq("1"), eq(60L), eq(TimeUnit.SECONDS)))
                .thenReturn(false);

        assertThatThrownBy(() -> service.sendCode("13812347890", "家长身份验证"))
                .isExactlyInstanceOf(BizException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.PARAM_INVALID.code());

        verify(smsService, never()).sendVerificationCode(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("手机号非法：拒绝发送")
    void sendCode_invalidPhone_rejected() {
        assertThatThrownBy(() -> service.sendCode("12345", "家长身份验证"))
                .isExactlyInstanceOf(BizException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.PARAM_INVALID.code());

        verify(smsService, never()).sendVerificationCode(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("TOC-049 并发发送：setIfAbsent 原子抢占冷却失败 → 拒绝（不重复发短信）")
    void sendCode_concurrentReservationRejected() {
        when(valueOps.setIfAbsent(eq("sms:cooldown:13812347890"), eq("1"), eq(60L), eq(TimeUnit.SECONDS)))
                .thenReturn(false);

        assertThatThrownBy(() -> service.sendCode("13812347890", "家长身份验证"))
                .isExactlyInstanceOf(BizException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.PARAM_INVALID.code());

        verify(smsService, never()).sendVerificationCode(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("TOC-049 发送成功：先原子抢占冷却键再发短信，最后写验证码")
    void sendCode_reservesCooldownBeforeSend() {
        when(valueOps.setIfAbsent(eq("sms:cooldown:13812347890"), eq("1"), eq(60L), eq(TimeUnit.SECONDS)))
                .thenReturn(true);
        when(smsService.sendVerificationCode(eq("13812347890"), anyString(), eq("家长身份验证")))
                .thenReturn(true);

        service.sendCode("13812347890", "家长身份验证");

        InOrder inOrder = inOrder(valueOps, smsService, redisTemplate);
        inOrder.verify(valueOps).setIfAbsent(eq("sms:cooldown:13812347890"), eq("1"), eq(60L), eq(TimeUnit.SECONDS));
        inOrder.verify(smsService).sendVerificationCode(eq("13812347890"), anyString(), eq("家长身份验证"));
        inOrder.verify(redisTemplate).execute(any(),
                eq(List.of("sms:code:13812347890", "sms:attempt:13812347890")), anyString(), eq("300"));
    }

    @Test
    @DisplayName("TOC-049 短信发送失败：释放已抢占的冷却键（失败不占冷却、不写验证码）")
    void sendCode_smsFailure_releasesReservedCooldown() {
        when(valueOps.setIfAbsent(eq("sms:cooldown:13812347890"), eq("1"), eq(60L), eq(TimeUnit.SECONDS)))
                .thenReturn(true);
        when(smsService.sendVerificationCode(eq("13812347890"), anyString(), eq("家长身份验证")))
                .thenReturn(false);

        assertThatThrownBy(() -> service.sendCode("13812347890", "家长身份验证"))
                .isExactlyInstanceOf(BizException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.INTERNAL_ERROR.code());

        verify(redisTemplate).delete("sms:cooldown:13812347890");
        verify(redisTemplate, never()).execute(any(), anyList(), any(Object[].class));
    }

    @Test
    @DisplayName("TOC-050 验证码校验成功：单脚本原子比对并消费（返回 1）")
    void verifyCode_success_consumesAtomically() {
        when(redisTemplate.execute(any(), anyList(), any(Object[].class))).thenReturn(1L);

        boolean ok = service.verifyCode("13812347890", "123456");

        assertThat(ok).isTrue();
        verify(redisTemplate).execute(any(),
                eq(List.of("sms:code:13812347890", "sms:attempt:13812347890")),
                eq("123456"), eq("5"), eq("300"));
        verify(valueOps, never()).get(anyString());
        verify(redisTemplate, never()).delete(anyString());
    }

    @Test
    @DisplayName("TOC-050 验证码错误：脚本返回 0 → 校验失败（失败计数在脚本内原子累加）")
    void verifyCode_wrongCode_returnsFalse() {
        when(redisTemplate.execute(any(), anyList(), any(Object[].class))).thenReturn(0L);

        assertThat(service.verifyCode("13812347890", "000000")).isFalse();
        verify(redisTemplate).execute(any(), anyList(), any(Object[].class));
    }

    @Test
    @DisplayName("TOC-050 验证码不存在或已过期（脚本返回 -1）→ 校验失败")
    void verifyCode_noCodeOrExpired_returnsFalse() {
        when(redisTemplate.execute(any(), anyList(), any(Object[].class))).thenReturn(-1L);

        assertThat(service.verifyCode("13812347890", "123456")).isFalse();
    }

    @Test
    @DisplayName("TOC-050 失败次数已超限/本次达到上限（脚本返回 -2/-3）→ 校验失败")
    void verifyCode_attemptsExhausted_returnsFalse() {
        when(redisTemplate.execute(any(), anyList(), any(Object[].class))).thenReturn(-2L, -3L);

        assertThat(service.verifyCode("13812347890", "123456")).isFalse();
        assertThat(service.verifyCode("13812347890", "123456")).isFalse();
    }

    @Test
    @DisplayName("TOC-050 Lua 返回 null（异常降级/未返回）→ 失败，不误放行")
    void verifyCode_nullScriptResult_returnsFalse() {
        when(redisTemplate.execute(any(), anyList(), any(Object[].class))).thenReturn(null);

        assertThat(service.verifyCode("13812347890", "123456")).isFalse();
    }

    @Test
    @DisplayName("TOC-050 手机号/验证码为 null → 直接 false，不访问 Redis")
    void verifyCode_nullArgs_returnsFalse() {
        assertThat(service.verifyCode(null, "123456")).isFalse();
        assertThat(service.verifyCode("13812347890", null)).isFalse();
        verify(redisTemplate, never()).execute(any(), anyList(), any(Object[].class));
    }
}
