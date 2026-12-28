package com.mindsafe.service.toc;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.mindsafe.common.exception.BizException;

import com.mindsafe.domain.entity.TocFamilyAccount;
import com.mindsafe.domain.mapper.TocFamilyAccountMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import com.mindsafe.service.security.FieldEncryptionService;
import com.mindsafe.service.sms.SmsService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

import org.springframework.core.env.StandardEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TocAuthService 测试（doing/85 TOC-001）
 * 覆盖：验证码发送（格式校验/60s 冷却/5 分钟 TTL）、注册（重复拒绝）、
 * 登录（未注册/已禁用拒绝）、验证码校验（错误/过期）。
 */
class TocAuthServiceTest {

    private TocFamilyAccountMapper accountMapper;
    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private FieldEncryptionService encService;
    private SmsService smsService;
    private Environment env;
    private TocAuthService service;

    @BeforeAll
    static void initMybatisMeta() {
        // LambdaQueryWrapper 生成 SQL 片段需要实体元数据（mock mapper 不经过 MyBatis 解析）
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.getTypeHandlerRegistry().register(java.util.UUID.class,
                org.apache.ibatis.type.ObjectTypeHandler.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), TocFamilyAccount.class);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        accountMapper = mock(TocFamilyAccountMapper.class);
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        // 默认模拟冷却键可成功抢占；冷却/并发用例单独覆盖为 false
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        // 默认模拟验证码单脚本原子校验成功（TOC-050 Lua 返回 1）；错误/超限/并发用例单独覆盖
        when(redisTemplate.execute(any(), anyList(), any(Object[].class))).thenReturn(1L);
        encService = mock(FieldEncryptionService.class);
        when(encService.encrypt(anyString())).thenAnswer(i -> i.getArgument(0)); // 透传（测试环境 encryption disabled）
        when(encService.encryptDeterministic(anyString())).thenAnswer(i -> i.getArgument(0)); // 透传（加密关闭语义）
        when(encService.decrypt(anyString())).thenAnswer(i -> i.getArgument(0));
        smsService = mock(SmsService.class);
        when(smsService.sendVerificationCode(anyString(), anyString(), anyString())).thenReturn(true);
        service = new TocAuthService(accountMapper, redisTemplate, encService, smsService);
        env = mock(Environment.class);
        when(env.acceptsProfiles("prod")).thenReturn(false);
        when(env.getProperty("mindsafe.sms.provider", "logging")).thenReturn("logging");
        service.setEnvironment(env);
    }

    @Test
    @DisplayName("sendCode：合法手机号生成 6 位验证码 + 调用 SmsService + 写入 Redis 5 分钟 TTL + logging 回显")
    void sendCodeOk() {
        var result = service.sendCode("13800138000");
        assertThat(result.get("phone")).isEqualTo("138****8000");
        assertThat((String) result.get("code")).matches("^\\d{6}$");
        verify(smsService).sendVerificationCode(eq("13800138000"), eq((String) result.get("code")), anyString());
        // TOC-050：验证码写入 + 清除旧失败计数改单脚本原子执行
        verify(redisTemplate).execute(any(),
                eq(java.util.List.of("toccode:13800138000", "toccode:13800138000:attempts")),
                eq((String) result.get("code")), eq("300"));
    }

    @Test
    @DisplayName("sendCode：prod 且 SMS_PROVIDER=logging 仍回显验证码（TOC-GATE-001 试点演示门禁）")
    void sendCodeProdLoggingEchoes() {
        when(env.acceptsProfiles("prod")).thenReturn(true);
        when(env.getProperty("mindsafe.sms.provider", "logging")).thenReturn("logging");

        var result = service.sendCode("13800138000");

        assertThat((String) result.get("code")).matches("^\\d{6}$");
        verify(smsService).sendVerificationCode(eq("13800138000"), anyString(), anyString());
    }

    @Test
    @DisplayName("sendCode：SMS_PROVIDER=aliyun 时真实发送且不回显验证码")
    void sendCodeAliyunNoEcho() {
        when(env.getProperty("mindsafe.sms.provider", "logging")).thenReturn("aliyun");

        var result = service.sendCode("13800138000");

        assertThat(result).doesNotContainKey("code");
        verify(smsService).sendVerificationCode(eq("13800138000"), anyString(), anyString());
        verify(redisTemplate).execute(any(),
                eq(java.util.List.of("toccode:13800138000", "toccode:13800138000:attempts")),
                anyString(), eq("300"));
    }

    @Test
    @DisplayName("sendCode：logging 模式但回显开关关闭（MINDSAFE_SMS_LOGGING_ECHO_CODE=false）→ 不回显验证码")
    void sendCodeLoggingEchoDisabled() {
        when(env.getProperty("mindsafe.sms.logging.echo-code", "true")).thenReturn("false");

        var result = service.sendCode("13800138000");

        assertThat(result).doesNotContainKey("code");
        verify(smsService).sendVerificationCode(eq("13800138000"), anyString(), anyString());
    }

    @Test
    @DisplayName("sendCode：短信发送失败 → 报错且释放冷却键/不写验证码")
    void sendCodeSmsFailure() {
        when(valueOps.setIfAbsent(eq("toccode:13800138000:cd"), anyString(), any(Duration.class))).thenReturn(true);
        when(smsService.sendVerificationCode(anyString(), anyString(), anyString())).thenReturn(false);

        assertThatThrownBy(() -> service.sendCode("13800138000"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("短信发送失败");
        verify(valueOps, never()).set(eq("toccode:13800138000"), anyString(), any());
        verify(redisTemplate).delete("toccode:13800138000:cd");
    }

    @Test
    @DisplayName("sendCode：非法手机号拒绝")
    void sendCodeInvalidPhone() {
        assertThatThrownBy(() -> service.sendCode("12345"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("手机号");
    }

    @Test
    @DisplayName("sendCode：60 秒冷却内拒绝重发")
    void sendCodeCooldown() {
        when(valueOps.setIfAbsent(eq("toccode:13800138000:cd"), anyString(), any(Duration.class))).thenReturn(false);
        assertThatThrownBy(() -> service.sendCode("13800138000"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("60 秒");
    }

    @Test
    @DisplayName("TOC-UP-028 sendCode：并发重发由原子冷却键拦截（不重复发送短信）")
    void sendCodeConcurrentDuplicateRejected() {
        when(valueOps.setIfAbsent(eq("toccode:13800138000:cd"), anyString(), any(Duration.class))).thenReturn(false);

        assertThatThrownBy(() -> service.sendCode("13800138000"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("60 秒");
        verify(smsService, never()).sendVerificationCode(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("register：验证码正确 → 创建账号")
    void registerOk() {
        when(accountMapper.selectOne(any())).thenReturn(null);
        TocFamilyAccount account = service.register("13800138000", "123456");
        assertThat(account.getPhone()).isEqualTo("13800138000");
        assertThat(account.getStatus()).isEqualTo(TocFamilyAccount.STATUS_ACTIVE);
        verify(accountMapper).insert(any(TocFamilyAccount.class));
    }

    @Test
    @DisplayName("register：验证码错误拒绝")
    void registerWrongCode() {
        when(redisTemplate.execute(any(), anyList(), any(Object[].class))).thenReturn(0L);
        assertThatThrownBy(() -> service.register("13800138000", "123456"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("验证码");
    }

    @Test
    @DisplayName("register：重复手机号拒绝")
    void registerDuplicate() {
        when(accountMapper.selectOne(any())).thenReturn(new TocFamilyAccount());
        assertThatThrownBy(() -> service.register("13800138000", "123456"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已注册");
    }

    @Test
    @DisplayName("login：验证码正确返回账号")
    void loginOk() {
        TocFamilyAccount existing = new TocFamilyAccount();
        existing.setPhone("13800138000");
        existing.setStatus(TocFamilyAccount.STATUS_ACTIVE);
        when(accountMapper.selectOne(any())).thenReturn(existing);
        assertThat(service.login("13800138000", "123456").getPhone()).isEqualTo("13800138000");
    }

    @Test
    @DisplayName("login：未注册账号拒绝")
    void loginNotFound() {
        when(accountMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> service.login("13800138000", "123456"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("先注册");
    }

    @Test
    @DisplayName("发布就绪加固：register/login 非法手机号直接拒绝（不写限流键）")
    void loginAndRegisterValidatePhone() {
        assertThatThrownBy(() -> service.login("abc", "123456"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("手机号");
        assertThatThrownBy(() -> service.register("1380013800", "123456"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("手机号");
        org.mockito.Mockito.verify(redisTemplate, never()).opsForValue();
    }

    @Test
    @DisplayName("发布就绪加固：验证码连续错误 5 次锁定并清除验证码")
    void verifyCodeTooManyAttemptsInvalidatesCode() {
        // TOC-050：第 5 次失败由单脚本原子废码并返回 -3
        when(redisTemplate.execute(any(), anyList(), any(Object[].class))).thenReturn(-3L);

        assertThatThrownBy(() -> service.login("13800138000", "123456"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("次数过多");
        verify(redisTemplate).execute(any(),
                eq(java.util.List.of("toccode:13800138000", "toccode:13800138000:attempts")),
                eq("123456"), eq("5"), eq("300"));
        // 废码与计数清理已在脚本内原子完成，不再单独 delete
        verify(redisTemplate, never()).delete("toccode:13800138000");
        verify(redisTemplate, never()).delete("toccode:13800138000:attempts");
    }

    @Test
    @DisplayName("TOC-050 验证码校验单脚本原子执行（不先 GET 非原子比较，不调用 increment/expire）")
    void verifyCodeWrongAttemptUsesAtomicScript() {
        when(redisTemplate.execute(any(), anyList(), any(Object[].class))).thenReturn(0L);

        assertThatThrownBy(() -> service.login("13800138000", "123456"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("验证码错误或已过期");
        verify(redisTemplate).execute(any(),
                eq(java.util.List.of("toccode:13800138000", "toccode:13800138000:attempts")),
                eq("123456"), eq("5"), eq("300"));
        verify(valueOps, never()).get("toccode:13800138000");
        verify(valueOps, never()).increment(anyString());
        verify(redisTemplate, never()).expire(anyString(), any(Duration.class));
    }

    @Test
    @DisplayName("发布就绪加固：并发重复注册唯一约束冲突 → 业务错误而非 500")
    void registerConcurrentDuplicate() {
        when(accountMapper.selectOne(any())).thenReturn(null);
        when(accountMapper.insert(any(TocFamilyAccount.class)))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("dup"));

        assertThatThrownBy(() -> service.register("13800138000", "123456"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已注册");
    }

    @Test
    @DisplayName("TOC-UP-033 验证码校验成功后原子消费：并发重放仅首个请求成功，落败请求不查询账号")
    void verifyCodeConcurrentReplayRejected() {
        // TOC-050：并发消费后脚本见不到验证码返回 -1，落败请求不查询账号
        when(redisTemplate.execute(any(), anyList(), any(Object[].class))).thenReturn(-1L);
        TocFamilyAccount existing = new TocFamilyAccount();
        existing.setPhone("13800138000");
        existing.setStatus(TocFamilyAccount.STATUS_ACTIVE);
        when(accountMapper.selectOne(any())).thenReturn(existing);

        assertThatThrownBy(() -> service.login("13800138000", "123456"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("验证码错误或已过期");
        verify(accountMapper, never()).selectOne(any());
        verify(redisTemplate, never()).delete("toccode:13800138000");
    }

    @Test
    @DisplayName("TOC-UP-043 速率限制使用 Lua 原子 INCR+EXPIRE，超限拒绝且不依赖非原子 increment/expire")
    void rateLimitUsesAtomicScript() {
        when(redisTemplate.execute(any(), anyList(), any(Object[].class))).thenReturn(11L);

        assertThatThrownBy(() -> service.sendCode("13800138000"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("操作过于频繁");
        verify(valueOps, never()).increment(anyString());
        verify(redisTemplate, never()).expire(anyString(), org.mockito.ArgumentMatchers.anyLong(),
                any(java.util.concurrent.TimeUnit.class));
    }

    @Test
    @DisplayName("login：禁用账号拒绝")
    void loginDisabled() {
        TocFamilyAccount existing = new TocFamilyAccount();
        existing.setStatus(TocFamilyAccount.STATUS_DISABLED);
        when(accountMapper.selectOne(any())).thenReturn(existing);
        assertThatThrownBy(() -> service.login("13800138000", "123456"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("禁用");
    }

    // ===== TOC-UP-044：启用字段加密（ENCRYPTION_ENABLED=true）后的 toC 手机号等值检索 =====

    private static final String REAL_ENC_KEY_BASE64;

    static {
        byte[] keyBytes = new byte[32];
        for (int i = 0; i < 32; i++) keyBytes[i] = (byte) i;
        REAL_ENC_KEY_BASE64 = Base64.getEncoder().encodeToString(keyBytes);
    }

    private TocAuthService encryptedService(FieldEncryptionService realEncryption) {
        TocAuthService encrypted = new TocAuthService(accountMapper, redisTemplate, realEncryption, smsService);
        encrypted.setEnvironment(env);
        return encrypted;
    }

    private org.mockito.stubbing.Answer<TocFamilyAccount> answerWhenStoredPhoneMatches(String storedPhone) {
        return invocation -> {
            Object wrapper = invocation.getArgument(0);
            if (!(wrapper instanceof com.baomidou.mybatisplus.core.conditions.AbstractWrapper<?, ?, ?> query)) {
                return null;
            }
            // MyBatis-Plus 参数在生成 SQL 片段时惰性写入 paramNameValuePairs；mock mapper 不执行 SQL，需先触发
            query.getSqlSegment();
            if (!query.getParamNameValuePairs().containsValue(storedPhone)) {
                return null;
            }
            TocFamilyAccount stored = new TocFamilyAccount();
            stored.setFamilyAccountId(UUID.randomUUID());
            stored.setPhone(storedPhone);
            stored.setStatus(TocFamilyAccount.STATUS_ACTIVE);
            return stored;
        };
    }

    @Test
    @DisplayName("TOC-UP-044 启用字段加密：注册写入可复现检索密文，登录同手机号可命中账号")
    void encryptionEnabled_registerAndLoginUseSearchableCipher() {
        FieldEncryptionService realEncryption =
                new FieldEncryptionService(true, REAL_ENC_KEY_BASE64, 1, "", new StandardEnvironment());
        TocAuthService encryptedAuth = encryptedService(realEncryption);
        String phone = "13900000001";
        when(accountMapper.selectOne(any())).thenReturn(null);

        String[] storedPhoneRef = new String[1];
        when(accountMapper.insert(any(TocFamilyAccount.class))).thenAnswer(invocation -> {
            storedPhoneRef[0] = ((TocFamilyAccount) invocation.getArgument(0)).getPhone();
            return 1;
        });
        encryptedAuth.register(phone, "123456");
        String storedPhone = storedPhoneRef[0];
        assertThat(storedPhone).isNotEqualTo(phone);
        assertThat(realEncryption.decrypt(storedPhone)).isEqualTo(phone);

        when(accountMapper.selectOne(any())).thenAnswer(answerWhenStoredPhoneMatches(storedPhone));

        TocFamilyAccount loggedIn = encryptedAuth.login(phone, "123456");
        assertThat(loggedIn.getPhone()).isEqualTo(phone);
    }

    @Test
    @DisplayName("TOC-UP-044 启用字段加密：同手机号二次注册被确定性密文命中并拒绝")
    void encryptionEnabled_duplicateRegisterRejected() {
        FieldEncryptionService realEncryption =
                new FieldEncryptionService(true, REAL_ENC_KEY_BASE64, 1, "", new StandardEnvironment());
        TocAuthService encryptedAuth = encryptedService(realEncryption);
        String phone = "13900000002";
        when(accountMapper.selectOne(any())).thenReturn(null);

        String[] storedPhoneRef = new String[1];
        when(accountMapper.insert(any(TocFamilyAccount.class))).thenAnswer(invocation -> {
            storedPhoneRef[0] = ((TocFamilyAccount) invocation.getArgument(0)).getPhone();
            return 1;
        });
        encryptedAuth.register(phone, "123456");
        String storedPhone = storedPhoneRef[0];
        assertThat(storedPhone).startsWith("v1d:");

        when(accountMapper.selectOne(any())).thenAnswer(answerWhenStoredPhoneMatches(storedPhone));

        assertThatThrownBy(() -> encryptedAuth.register(phone, "123456"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已注册");
        verify(accountMapper, org.mockito.Mockito.times(1)).insert(any(TocFamilyAccount.class));
    }
}
