package com.mindsafe.service.toc;

import com.mindsafe.domain.entity.Device;
import com.mindsafe.domain.entity.DeviceBinding;
import com.mindsafe.domain.mapper.DeviceBindingMapper;
import com.mindsafe.domain.mapper.DeviceMapper;
import com.mindsafe.service.device.DevicePreferenceService;
import com.mindsafe.service.device.DeviceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TocDeviceService 测试（doing/85 TOC-003）
 * 覆盖：绑定（FAMILY 类型 + 家庭账号归属 + 可选孩子档案）、解绑、家庭设备列表（FAMILY 过滤）。
 */
class TocDeviceServiceTest {

    private DeviceService deviceService;
    private com.mindsafe.domain.mapper.DeviceMapper deviceMapper;
    private com.mindsafe.domain.mapper.DeviceBindingMapper bindingMapper;
    private com.mindsafe.domain.mapper.TocChildProfileMapper childProfileMapper;
    private DevicePreferenceService preferenceService;
    private TocDeviceService service;

    private final UUID familyAccountId = UUID.randomUUID();
    private final String deviceCode = "K7M2P9XW4AQ";

    @BeforeEach
    void setUp() {
        deviceService = mock(DeviceService.class);
        deviceMapper = mock(com.mindsafe.domain.mapper.DeviceMapper.class);
        bindingMapper = mock(com.mindsafe.domain.mapper.DeviceBindingMapper.class);
        childProfileMapper = mock(com.mindsafe.domain.mapper.TocChildProfileMapper.class);
        preferenceService = mock(DevicePreferenceService.class);
        service = new TocDeviceService(deviceService, bindingMapper, deviceMapper, childProfileMapper,
                preferenceService);
    }

    @Test
    @DisplayName("bind：委托 DeviceService 以 FAMILY 类型 + 家庭账号绑定（profileId 归属当前家庭）")
    void bindDelegatesWithFamilyType() {
        UUID profileId = UUID.randomUUID();
        com.mindsafe.domain.entity.TocChildProfile profile = new com.mindsafe.domain.entity.TocChildProfile();
        profile.setProfileId(profileId);
        profile.setFamilyAccountId(familyAccountId);
        when(childProfileMapper.selectById(profileId)).thenReturn(profile);
        when(deviceService.bind(deviceCode, DeviceBinding.BIND_TYPE_FAMILY, familyAccountId,
                profileId, "123456", "acc-1"))
                .thenReturn(Map.of("status", "ONLINE_BOUND"));

        var result = service.bind(familyAccountId, deviceCode, profileId, "123456", "acc-1");

        assertThat(result.get("status")).isEqualTo("ONLINE_BOUND");
        verify(deviceService).bind(deviceCode, DeviceBinding.BIND_TYPE_FAMILY,
                familyAccountId, profileId, "123456", "acc-1");
    }

    @Test
    @DisplayName("bind：profileId 不属于当前家庭 → FORBIDDEN，不委托绑定")
    void bindCrossFamilyProfileDenied() {
        UUID profileId = UUID.randomUUID();
        com.mindsafe.domain.entity.TocChildProfile other = new com.mindsafe.domain.entity.TocChildProfile();
        other.setProfileId(profileId);
        other.setFamilyAccountId(UUID.randomUUID());
        when(childProfileMapper.selectById(profileId)).thenReturn(other);

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> service.bind(familyAccountId, deviceCode, profileId, "123456", "acc-1"))
                .isInstanceOf(com.mindsafe.common.exception.BizException.class)
                .hasMessageContaining("不属于当前家庭");
        org.mockito.Mockito.verify(deviceService, org.mockito.Mockito.never())
                .bind(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("bind：无孩子档案（null profileId）也可绑定（家庭级）")
    void bindWithoutProfile() {
        when(deviceService.bind(deviceCode, DeviceBinding.BIND_TYPE_FAMILY, familyAccountId,
                null, "123456", "acc-1"))
                .thenReturn(Map.of("status", "ONLINE_BOUND"));
        service.bind(familyAccountId, deviceCode, null, "123456", "acc-1");
        verify(deviceService).bind(deviceCode, DeviceBinding.BIND_TYPE_FAMILY,
                familyAccountId, null, "123456", "acc-1");
    }

    @Test
    @DisplayName("unbind：委托 DeviceService（AD-004 归属校验通过后）")
    void unbindDelegates() {
        // AD-004：unbind 前置校验设备存在且属于该家庭——mock 设备与绑定计数
        Device device = new Device();
        device.setDeviceId(java.util.UUID.randomUUID());
        device.setDeviceCode(deviceCode);
        when(deviceMapper.selectOne(any())).thenReturn(device);
        when(bindingMapper.selectCount(any())).thenReturn(1L);

        service.unbind(familyAccountId, deviceCode, "acc-1");
        verify(deviceService).unbind(deviceCode, "acc-1");
        verify(preferenceService).deletePreferences(familyAccountId, deviceCode);
    }

    @Test
    @DisplayName("listDevices：按 FAMILY + 家庭账号过滤")
    void listDevicesFilteredByFamily() {
        when(deviceService.listDevices(DeviceBinding.BIND_TYPE_FAMILY, familyAccountId))
                .thenReturn(List.of());
        assertThat(service.listDevices(familyAccountId)).isEmpty();
        verify(deviceService).listDevices(DeviceBinding.BIND_TYPE_FAMILY, familyAccountId);
    }

    @Test
    @DisplayName("TOC-UP-041 setPreferences：归属校验 + 保写入 + 写入后再次校验")
    void setPreferencesDelegatesAndRechecksOwnership() {
        Device device = new Device();
        device.setDeviceId(UUID.randomUUID());
        device.setDeviceCode(deviceCode);
        when(deviceMapper.selectOne(any())).thenReturn(device);
        when(bindingMapper.selectCount(any())).thenReturn(1L);
        when(preferenceService.setPreferences(familyAccountId, deviceCode, 60, "bobo", "gentle"))
                .thenReturn(Map.of("volume", 60));

        var result = service.setPreferences(familyAccountId, deviceCode, 60, "bobo", "gentle");

        assertThat(result.get("volume")).isEqualTo(60);
        verify(bindingMapper, org.mockito.Mockito.times(2)).selectCount(any());
        verify(preferenceService).setPreferences(familyAccountId, deviceCode, 60, "bobo", "gentle");
    }

    @Test
    @DisplayName("TOC-UP-041 setPreferences：写入期间设备被并发解绑 → 清理偏好并拒绝")
    void setPreferencesCleansUpWhenUnbindRaceDetected() {
        Device device = new Device();
        device.setDeviceId(UUID.randomUUID());
        device.setDeviceCode(deviceCode);
        when(deviceMapper.selectOne(any())).thenReturn(device);
        when(bindingMapper.selectCount(any())).thenReturn(1L, 0L);
        when(preferenceService.setPreferences(familyAccountId, deviceCode, null, null, null))
                .thenReturn(new java.util.HashMap<>());

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> service.setPreferences(familyAccountId, deviceCode, null, null, null))
                .isInstanceOf(com.mindsafe.common.exception.BizException.class)
                .hasMessageContaining("不属于当前家庭");
        verify(preferenceService).deletePreferences(familyAccountId, deviceCode);
    }

    @Test
    @DisplayName("TOC-UP-031 unbind 声明 @Transactional（解绑 + 偏好清理原子性）")
    void unbindIsTransactional() throws Exception {
        org.assertj.core.api.Assertions.assertThat(
                        TocDeviceService.class.getMethod("unbind", UUID.class, String.class, String.class)
                                .getAnnotation(org.springframework.transaction.annotation.Transactional.class))
                .isNotNull();
    }

    @Test
    @DisplayName("TOC-UP-032 unbind 对 BizException 不回滚外层事务（隐私删除 catch 跳过失败设备仍可提交）")
    void unbindBizExceptionDoesNotMarkCallerRollbackOnly() throws Exception {
        java.lang.reflect.Method method = TocDeviceService.class.getMethod(
                "unbind", UUID.class, String.class, String.class);
        org.springframework.transaction.annotation.Transactional ann =
                method.getAnnotation(org.springframework.transaction.annotation.Transactional.class);
        org.assertj.core.api.Assertions.assertThat(ann).isNotNull();
        org.assertj.core.api.Assertions.assertThat(ann.noRollbackFor())
                .contains(com.mindsafe.common.exception.BizException.class);
        org.springframework.transaction.interceptor.TransactionAttribute attr =
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()
                        .getTransactionAttribute(method, TocDeviceService.class);
        org.assertj.core.api.Assertions.assertThat(attr).isNotNull();
        org.assertj.core.api.Assertions.assertThat(attr.rollbackOn(
                new com.mindsafe.common.exception.BizException(10001, "biz"))).isFalse();
    }
}
