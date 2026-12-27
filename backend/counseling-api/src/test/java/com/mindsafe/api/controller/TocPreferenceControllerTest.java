package com.mindsafe.api.controller;

import com.mindsafe.common.exception.BizException;
import com.mindsafe.api.security.JwtAuthenticationFilter.TenantContext;
import com.mindsafe.service.device.DevicePreferenceService;
import com.mindsafe.service.toc.TocDeviceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TocPreferenceController 测试（doing/85 TOC-006）
 * 覆盖：查询（无偏好 404）、设置（家庭隔离 + 音量校验 400）。
 */
class TocPreferenceControllerTest {

    private DevicePreferenceService preferenceService;
    private TocDeviceService tocDeviceService;
    private TocPreferenceController controller;

    private final UUID familyAccountId = UUID.randomUUID();
    private final Authentication auth = mock(Authentication.class);

    @BeforeEach
    void setUp() {
        preferenceService = mock(DevicePreferenceService.class);
        tocDeviceService = mock(TocDeviceService.class);
        controller = new TocPreferenceController(preferenceService, tocDeviceService);
        when(auth.getDetails()).thenReturn(new TenantContext(null, familyAccountId, "toc_parent"));
    }

    @Test
    @DisplayName("get：无偏好返回 404")
    void getNotFound() {
        when(preferenceService.getPreferences(familyAccountId, "K7M2P9XW4AQ")).thenReturn(null);
        assertThatThrownBy(() -> controller.get(auth, "K7M2P9XW4AQ")).isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("set：保存偏好成功（委托 TocDeviceService 归属前后校验）")
    void setOk() {
        when(tocDeviceService.setPreferences(familyAccountId, "K7M2P9XW4AQ", 60, "qingyu", "gentle"))
                .thenReturn(Map.of("volume", 60));
        var response = controller.set(auth, "K7M2P9XW4AQ",
                Map.of("volume", 60, "voicePersona", "qingyu", "dialoguePref", "gentle"));
        assertThat(response.code()).isEqualTo(0);
        assertThat(response.data().get("volume")).isEqualTo(60);
        verify(tocDeviceService).setPreferences(familyAccountId, "K7M2P9XW4AQ", 60, "qingyu", "gentle");
        verify(preferenceService, org.mockito.Mockito.never())
                .setPreferences(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("set：音量越界转 400")
    void setInvalidVolume() {
        when(tocDeviceService.setPreferences(familyAccountId, "K7M2P9XW4AQ", 150, null, null))
                .thenThrow(new IllegalArgumentException("音量范围为 0-100"));
        assertThatThrownBy(() -> controller.set(auth, "K7M2P9XW4AQ", Map.of("volume", 150)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("0-100");
    }

    @Test
    @DisplayName("set：设备不属于当前家庭 → 归属校验拒绝，不写入偏好（防跨家庭偏好投毒）")
    void setCrossFamilyDeviceDenied() {
        when(tocDeviceService.setPreferences(familyAccountId, "K7M2P9XW4AQ", 60, null, null))
                .thenThrow(new BizException(com.mindsafe.common.dto.ErrorCode.FORBIDDEN, "该设备不属于当前家庭"));

        assertThatThrownBy(() -> controller.set(auth, "K7M2P9XW4AQ", Map.of("volume", 60)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不属于当前家庭");
        verify(preferenceService, org.mockito.Mockito.never())
                .setPreferences(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("get：设备不属于当前家庭 → 归属校验拒绝")
    void getCrossFamilyDeviceDenied() {
        org.mockito.Mockito.doThrow(new BizException(com.mindsafe.common.dto.ErrorCode.FORBIDDEN, "该设备不属于当前家庭"))
                .when(tocDeviceService).requireFamilyDevice(familyAccountId, "K7M2P9XW4AQ");

        assertThatThrownBy(() -> controller.get(auth, "K7M2P9XW4AQ"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不属于当前家庭");
        verify(preferenceService, org.mockito.Mockito.never()).getPreferences(any(), any());
    }
}
