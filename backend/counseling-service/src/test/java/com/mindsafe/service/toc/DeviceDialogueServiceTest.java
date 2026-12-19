package com.mindsafe.service.toc;

import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.domain.entity.Device;
import com.mindsafe.domain.entity.DeviceBinding;
import com.mindsafe.domain.entity.TocChildProfile;
import com.mindsafe.domain.entity.TocFamilyAccount;
import com.mindsafe.domain.mapper.DeviceBindingMapper;
import com.mindsafe.domain.mapper.DeviceMapper;
import com.mindsafe.domain.mapper.TocChildProfileMapper;
import com.mindsafe.domain.mapper.TocFamilyAccountMapper;
import com.mindsafe.service.audit.AuditLogService;
import com.mindsafe.service.device.DeviceSecurityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DeviceDialogueService 测试（doing/100 §4.3）：设备 token → 家庭绑定 → 孩子选择 → 影子身份/同意。
 */
class DeviceDialogueServiceTest {

    private DeviceMapper deviceMapper;
    private DeviceBindingMapper bindingMapper;
    private TocFamilyAccountMapper familyMapper;
    private TocChildProfileMapper childMapper;
    private DeviceSecurityService securityService;
    private TocChildIdentityService identityService;
    private AuditLogService auditLogService;
    private DeviceDialogueService service;

    private final String deviceCode = "K7M2P9XW4AQ";
    private final UUID deviceId = UUID.randomUUID();
    private final UUID familyId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        deviceMapper = mock(DeviceMapper.class);
        bindingMapper = mock(DeviceBindingMapper.class);
        familyMapper = mock(TocFamilyAccountMapper.class);
        childMapper = mock(TocChildProfileMapper.class);
        securityService = mock(DeviceSecurityService.class);
        identityService = mock(TocChildIdentityService.class);
        auditLogService = mock(AuditLogService.class);
        service = new DeviceDialogueService(deviceMapper, bindingMapper, familyMapper, childMapper,
                securityService, identityService, auditLogService);
    }

    private Device device() {
        Device d = new Device();
        d.setDeviceId(deviceId);
        d.setDeviceCode(deviceCode);
        d.setStatus(Device.STATUS_ONLINE_BOUND);
        return d;
    }

    private DeviceBinding familyBinding() {
        DeviceBinding b = new DeviceBinding();
        b.setBindingId(UUID.randomUUID());
        b.setDeviceId(deviceId);
        b.setBindType(DeviceBinding.BIND_TYPE_FAMILY);
        b.setBindTargetId(familyId);
        b.setStatus(DeviceBinding.STATUS_ACTIVE);
        return b;
    }

    private TocChildProfile child(String nickname) {
        TocChildProfile p = new TocChildProfile();
        p.setProfileId(UUID.randomUUID());
        p.setFamilyAccountId(familyId);
        p.setNickname(nickname);
        return p;
    }

    private TocFamilyAccount activeAccount() {
        TocFamilyAccount a = new TocFamilyAccount();
        a.setFamilyAccountId(familyId);
        a.setStatus(TocFamilyAccount.STATUS_ACTIVE);
        return a;
    }

    private void stubHappyPath(List<TocChildProfile> profiles) {
        when(deviceMapper.selectOne(any())).thenReturn(device());
        when(securityService.validateToken("DVC_OK", deviceCode)).thenReturn(true);
        when(bindingMapper.selectOne(any())).thenReturn(familyBinding());
        when(familyMapper.selectById(familyId)).thenReturn(activeAccount());
        when(childMapper.selectList(any())).thenReturn(profiles);
    }

    @Test
    @DisplayName("单孩家庭：未传 profileId 自动选中唯一孩子，确保影子用户/同意并审计")
    void singleChildAutoSelected() {
        TocChildProfile child = child("小明");
        stubHappyPath(List.of(child));

        DeviceDialogueService.OpenSession result = service.openSession(deviceCode, "DVC_OK", null);

        assertThat(result.profileId()).isEqualTo(child.getProfileId());
        assertThat(result.nickname()).isEqualTo("小明");
        assertThat(result.familyAccountId()).isEqualTo(familyId);
        verify(identityService).ensureForProfile(child);
        verify(auditLogService).log(eq(com.mindsafe.common.tenant.TocTenant.TENANT_ID),
                eq(child.getProfileId()), eq("TOC_DEVICE_LOGIN"), eq("device"), eq(deviceId), any());
    }

    @Test
    @DisplayName("多孩家庭：传入本人家庭 profileId 选中该孩子")
    void multiChildRequestedSelected() {
        TocChildProfile c1 = child("小明");
        TocChildProfile c2 = child("小红");
        stubHappyPath(List.of(c1, c2));

        DeviceDialogueService.OpenSession result = service.openSession(deviceCode, "DVC_OK", c2.getProfileId());

        assertThat(result.profileId()).isEqualTo(c2.getProfileId());
        assertThat(result.nickname()).isEqualTo("小红");
        verify(identityService).ensureForProfile(c2);
    }

    @Test
    @DisplayName("多孩家庭：未传 profileId 且无默认 → 提示选择孩子")
    void multiChildNoSelectionRejected() {
        stubHappyPath(List.of(child("小明"), child("小红")));

        assertThatThrownBy(() -> service.openSession(deviceCode, "DVC_OK", null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("请选择孩子")
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.PARAM_INVALID);
    }

    @Test
    @DisplayName("跨家庭 profileId → 403 拒绝")
    void foreignProfileRejected() {
        stubHappyPath(List.of(child("小明")));

        assertThatThrownBy(() -> service.openSession(deviceCode, "DVC_OK", UUID.randomUUID()))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    @DisplayName("设备 token 无效 → 401")
    void invalidDeviceTokenRejected() {
        when(deviceMapper.selectOne(any())).thenReturn(device());
        when(securityService.validateToken("BAD", deviceCode)).thenReturn(false);

        assertThatThrownBy(() -> service.openSession(deviceCode, "BAD", null))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    @DisplayName("未绑定家庭 → 400 提示家长绑定")
    void unboundFamilyRejected() {
        when(deviceMapper.selectOne(any())).thenReturn(device());
        when(securityService.validateToken("DVC_OK", deviceCode)).thenReturn(true);
        when(bindingMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> service.openSession(deviceCode, "DVC_OK", null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("未绑定家庭");
    }

    @Test
    @DisplayName("家庭账号禁用 → 403")
    void disabledAccountRejected() {
        when(deviceMapper.selectOne(any())).thenReturn(device());
        when(securityService.validateToken("DVC_OK", deviceCode)).thenReturn(true);
        when(bindingMapper.selectOne(any())).thenReturn(familyBinding());
        TocFamilyAccount disabled = activeAccount();
        disabled.setStatus(TocFamilyAccount.STATUS_DISABLED);
        when(familyMapper.selectById(familyId)).thenReturn(disabled);

        assertThatThrownBy(() -> service.openSession(deviceCode, "DVC_OK", null))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    @DisplayName("家庭无孩子档案 → 400 提示家长创建档案")
    void noProfilesRejected() {
        stubHappyPath(List.of());

        assertThatThrownBy(() -> service.openSession(deviceCode, "DVC_OK", null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("创建孩子档案");
    }
}
