package com.mindsafe.service.toc;

import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.domain.entity.ConsentRecord;
import com.mindsafe.domain.entity.TocChildProfile;
import com.mindsafe.domain.entity.User;
import com.mindsafe.domain.mapper.ConsentRecordMapper;
import com.mindsafe.domain.mapper.UserMapper;
import com.mindsafe.service.audit.AuditLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TocChildIdentityService 测试（doing/100 §4.2）：影子用户 + 监护人同意同步、映射规则、冲突防护。
 */
class TocChildIdentityServiceTest {

    private UserMapper userMapper;
    private ConsentRecordMapper consentRecordMapper;
    private AuditLogService auditLogService;
    private TocChildIdentityService service;

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        consentRecordMapper = mock(ConsentRecordMapper.class);
        auditLogService = mock(AuditLogService.class);
        service = new TocChildIdentityService(userMapper, consentRecordMapper, auditLogService);
    }

    private TocChildProfile profile() {
        TocChildProfile p = new TocChildProfile();
        p.setProfileId(UUID.randomUUID());
        p.setFamilyAccountId(UUID.randomUUID());
        p.setNickname("小明");
        p.setAge(8);
        p.setGender("MALE");
        return p;
    }

    @Test
    @DisplayName("新建档案：插入影子用户（profileId=userId, tenant=TOC）+ 监护人同意记录 + 审计")
    void createsShadowUserAndConsent() {
        TocChildProfile p = profile();
        when(userMapper.selectById(p.getProfileId())).thenReturn(null);
        when(consentRecordMapper.selectCount(any())).thenReturn(0L);

        service.ensureForProfile(p);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(userCaptor.capture());
        User saved = userCaptor.getValue();
        assertThat(saved.getUserId()).isEqualTo(p.getProfileId());
        assertThat(saved.getTenantId()).isEqualTo(TocTenant.TENANT_ID);
        assertThat(saved.getUserType()).isEqualTo(User.USER_TYPE_STUDENT);
        assertThat(saved.getPseudonym()).isEqualTo("小明");
        assertThat(saved.getGender()).isEqualTo("male");
        assertThat(saved.getGradeCode()).isEqualTo("3");
        assertThat(saved.getStatus()).isEqualTo(User.STATUS_ACTIVE);
        assertThat(saved.getPasswordHash()).isNull();
        assertThat(saved.getPinHash()).isNull();

        ArgumentCaptor<ConsentRecord> consentCaptor = ArgumentCaptor.forClass(ConsentRecord.class);
        verify(consentRecordMapper).insert(consentCaptor.capture());
        ConsentRecord consent = consentCaptor.getValue();
        assertThat(consent.getUserId()).isEqualTo(p.getProfileId());
        assertThat(consent.getTenantId()).isEqualTo(TocTenant.TENANT_ID);
        assertThat(consent.getConsentType()).isEqualTo(TocTenant.CONSENT_TYPE);
        assertThat(consent.getConsentVersion()).isEqualTo(TocTenant.CONSENT_VERSION);

        verify(auditLogService).log(eq(TocTenant.TENANT_ID), eq(p.getProfileId()),
                eq("TOC_CONSENT_RECORDED"), eq("toc_child_profile"), eq(p.getProfileId()), any());
    }

    @Test
    @DisplayName("已存在影子用户且已有同意：更新昵称/性别/年级，不重复插同意")
    void updatesExistingAndSkipsDuplicateConsent() {
        TocChildProfile p = profile();
        p.setAge(10);
        p.setGender("FEMALE");
        User existing = new User();
        existing.setUserId(p.getProfileId());
        existing.setTenantId(TocTenant.TENANT_ID);
        when(userMapper.selectById(p.getProfileId())).thenReturn(existing);
        when(consentRecordMapper.selectCount(any())).thenReturn(1L);

        service.ensureForProfile(p);

        // 显式 SQL 更新（支持 gender 置 null），不再走 updateById 的 NOT_NULL 跳过策略
        verify(userMapper).updateTocShadowProfile(eq(p.getProfileId()), eq(TocTenant.TENANT_ID),
                eq("小明"), eq("female"), eq("5"), any());
        verify(userMapper, never()).updateById(any(User.class));
        verify(userMapper, never()).insert(any(User.class));
        verify(consentRecordMapper, never()).insert(any(ConsentRecord.class));
        verify(auditLogService, never()).log(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("更新档案性别为未指定：显式 SET gender=null（不因 NOT_NULL 跳过旧值）")
    void clearsGenderWhenUnspecified() {
        TocChildProfile p = profile();
        p.setGender("UNSPECIFIED");
        User existing = new User();
        existing.setUserId(p.getProfileId());
        existing.setTenantId(TocTenant.TENANT_ID);
        existing.setGender("male");
        when(userMapper.selectById(p.getProfileId())).thenReturn(existing);
        when(consentRecordMapper.selectCount(any())).thenReturn(1L);

        service.ensureForProfile(p);

        verify(userMapper).updateTocShadowProfile(eq(p.getProfileId()), eq(TocTenant.TENANT_ID),
                eq("小明"), isNull(), eq("3"), any());
        verify(userMapper, never()).updateById(any(User.class));
    }

    @Test
    @DisplayName("profileId 与非 toC 现有用户冲突 → 拒绝（避免污染真实用户）")
    void conflictWithOtherTenantUserRejected() {
        TocChildProfile p = profile();
        User other = new User();
        other.setUserId(p.getProfileId());
        other.setTenantId(UUID.randomUUID());
        when(userMapper.selectById(p.getProfileId())).thenReturn(other);

        assertThatThrownBy(() -> service.ensureForProfile(p))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("冲突");
        verify(userMapper, times(0)).insert(any(User.class));
    }

    @Test
    @DisplayName("性别/年龄映射规则")
    void mappingRules() {
        assertThat(TocChildIdentityService.mapGender("MALE")).isEqualTo("male");
        assertThat(TocChildIdentityService.mapGender("FEMALE")).isEqualTo("female");
        assertThat(TocChildIdentityService.mapGender("UNSPECIFIED")).isNull();
        assertThat(TocChildIdentityService.mapGender(null)).isNull();
        assertThat(TocChildIdentityService.mapGrade(null)).isEqualTo("4");
        assertThat(TocChildIdentityService.mapGrade(5)).isEqualTo("1");
        assertThat(TocChildIdentityService.mapGrade(6)).isEqualTo("1");
        assertThat(TocChildIdentityService.mapGrade(8)).isEqualTo("3");
        assertThat(TocChildIdentityService.mapGrade(12)).isEqualTo("6");
        assertThat(TocChildIdentityService.mapGrade(15)).isEqualTo("6");
    }
}
