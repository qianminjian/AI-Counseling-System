package com.mindsafe.service.toc;

import com.mindsafe.ai.safety.CrisisHotlineProvider;
import com.mindsafe.common.enums.RiskLevel;
import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.domain.entity.TocChildProfile;
import com.mindsafe.domain.entity.TocFamilyAccount;
import com.mindsafe.domain.mapper.TocChildProfileMapper;
import com.mindsafe.domain.mapper.TocFamilyAccountMapper;
import com.mindsafe.service.security.FieldEncryptionService;
import com.mindsafe.service.sms.SmsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TocGuardianAlertService 测试（doing/102 §3.3）：ORANGE/RED 家长预警、去重、非 TOC 忽略、失败降级。
 */
class TocGuardianAlertServiceTest {

    private TocChildProfileMapper childProfileMapper;
    private TocFamilyAccountMapper familyAccountMapper;
    private FieldEncryptionService encryptionService;
    private SmsService smsService;
    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private TocGuardianAlertService service;

    private final UUID profileId = UUID.randomUUID();
    private final UUID familyId = UUID.randomUUID();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        childProfileMapper = mock(TocChildProfileMapper.class);
        familyAccountMapper = mock(TocFamilyAccountMapper.class);
        encryptionService = mock(FieldEncryptionService.class);
        smsService = mock(SmsService.class);
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(encryptionService.decrypt(anyString())).thenReturn("13800138000");
        when(smsService.sendGuardianAlert(anyString(), anyString(), anyString())).thenReturn(true);

        TocChildProfile profile = new TocChildProfile();
        profile.setProfileId(profileId);
        profile.setFamilyAccountId(familyId);
        when(childProfileMapper.selectById(profileId)).thenReturn(profile);
        TocFamilyAccount account = new TocFamilyAccount();
        account.setFamilyAccountId(familyId);
        account.setPhone("v1:cipher");
        when(familyAccountMapper.selectById(familyId)).thenReturn(account);

        service = new TocGuardianAlertService(childProfileMapper, familyAccountMapper,
                encryptionService, smsService, redisTemplate, new CrisisHotlineProvider("400-161-9995"));
    }

    @Test
    @DisplayName("非 TOC 租户 / YELLOW 及以下 → 不触发家长预警")
    void ignoresNonTocAndLowLevel() {
        service.notifyRisk(UUID.randomUUID(), profileId, RiskLevel.RED, "self_harm");
        service.notifyRisk(TocTenant.TENANT_ID, profileId, RiskLevel.YELLOW, "academic_stress");

        verify(smsService, never()).sendGuardianAlert(anyString(), anyString(), anyString());
        verify(redisTemplate, never()).opsForValue();
    }

    @Test
    @DisplayName("TOC ORANGE → 发送泛化预警短信（含免责声明、不含原话），Redis 去重键写入")
    void sendsOrangeAlert() {
        service.notifyRisk(TocTenant.TENANT_ID, profileId, RiskLevel.ORANGE, "bullying");

        ArgumentCaptor<String> msg = ArgumentCaptor.forClass(String.class);
        verify(smsService).sendGuardianAlert(eq("13800138000"), eq("需要重视"), msg.capture());
        assertThat(msg.getValue()).contains("非医疗诊断").contains("400-161-9995");
        assertThat(msg.getValue()).doesNotContain("bull"); // 不含内部类别
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(valueOps).setIfAbsent(key.capture(), eq("1"), eq(Duration.ofHours(1)));
        assertThat(key.getValue()).isEqualTo("toc:guardian-alert:" + profileId + ":2");
        verify(redisTemplate, never()).delete(anyString());
    }

    @Test
    @DisplayName("同等级 1 小时内去重命中 → 跳过短信")
    void dedupSkipsSms() {
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);

        service.notifyRisk(TocTenant.TENANT_ID, profileId, RiskLevel.ORANGE, "thinking");

        verify(smsService, never()).sendGuardianAlert(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Redis 异常 fail-open → 仍发送预警（安全优先）")
    void redisFailureStillSends() {
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new RuntimeException("redis down"));

        service.notifyRisk(TocTenant.TENANT_ID, profileId, RiskLevel.ORANGE, "thinking");

        verify(smsService).sendGuardianAlert(eq("13800138000"), eq("需要重视"), anyString());
    }

    @Test
    @DisplayName("RED → 紧急预警文案含「立即重视」+ 热线；短信失败不抛出且释放去重键供重试")
    void redAlertAndSmsFailureNoThrow() {
        when(smsService.sendGuardianAlert(anyString(), anyString(), anyString())).thenReturn(false);

        service.notifyRisk(TocTenant.TENANT_ID, profileId, RiskLevel.RED, "self_harm");

        ArgumentCaptor<String> msg = ArgumentCaptor.forClass(String.class);
        verify(smsService).sendGuardianAlert(eq("13800138000"), eq("紧急关注"), msg.capture());
        assertThat(msg.getValue()).contains("立即重视").contains("400-161-9995");
        // 发布就绪加固：发送失败释放去重键，后续事件可重试（避免 1h 静默丢预警）
        verify(redisTemplate).delete("toc:guardian-alert:" + profileId + ":3");
    }

    @Test
    @DisplayName("发布就绪加固：发送异常时释放去重键且不抛出")
    void smsExceptionReleasesDedupAndNoThrow() {
        when(smsService.sendGuardianAlert(anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("sms gateway down"));

        service.notifyRisk(TocTenant.TENANT_ID, profileId, RiskLevel.ORANGE, "thinking");

        verify(redisTemplate).delete("toc:guardian-alert:" + profileId + ":2");
    }

    @Test
    @DisplayName("发布就绪加固：档案/账号缺失时释放去重键")
    void missingProfileReleasesDedup() {
        when(childProfileMapper.selectById(profileId)).thenReturn(null);

        service.notifyRisk(TocTenant.TENANT_ID, profileId, RiskLevel.ORANGE, "thinking");

        verify(smsService, never()).sendGuardianAlert(anyString(), anyString(), anyString());
        verify(redisTemplate).delete("toc:guardian-alert:" + profileId + ":2");
    }
}
