package com.mindsafe.api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mindsafe.api.security.JwtTokenProvider;
import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.domain.entity.User;
import com.mindsafe.service.device.DeviceService;
import com.mindsafe.service.toc.DeviceDialogueService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DeviceDialogueController 测试（doing/100 §4.3）：设备会话身份 + 凭证续期端点契约。
 */
class DeviceDialogueControllerTest {

    private DeviceDialogueService dialogueService;
    private DeviceService deviceService;
    private JwtTokenProvider jwtTokenProvider;
    private DeviceDialogueController controller;

    @BeforeEach
    void setUp() {
        dialogueService = mock(DeviceDialogueService.class);
        deviceService = mock(DeviceService.class);
        jwtTokenProvider = mock(JwtTokenProvider.class);
        controller = new DeviceDialogueController(dialogueService, deviceService,
                jwtTokenProvider, new ObjectMapper());
    }

    @Test
    @DisplayName("session：设备兑换孩子会话身份 → 签发 TOC 租户 accessToken")
    void openSessionOk() {
        UUID profileId = UUID.randomUUID();
        UUID familyId = UUID.randomUUID();
        when(dialogueService.openSession("K7M2P9XW4AQ", "DVC_OK", profileId))
                .thenReturn(new DeviceDialogueService.OpenSession(profileId, "小明", familyId));
        when(jwtTokenProvider.generateToken(profileId, User.USER_TYPE_STUDENT, TocTenant.TENANT_ID))
                .thenReturn("jwt-access");
        when(jwtTokenProvider.getAccessExpirationSeconds()).thenReturn(7200L);

        var resp = controller.openSession("DVC_OK",
                new DeviceDialogueController.SessionRequest("K7M2P9XW4AQ", profileId));

        assertThat(resp.code()).isEqualTo(0);
        Map<String, Object> data = resp.data();
        assertThat(data.get("userId")).isEqualTo(profileId.toString());
        assertThat(data.get("displayName")).isEqualTo("小明");
        assertThat(data.get("accessToken")).isEqualTo("jwt-access");
        assertThat(data.get("expiresInSeconds")).isEqualTo(7200L);
        @SuppressWarnings("unchecked")
        Map<String, Object> profile = (Map<String, Object>) data.get("profile");
        assertThat(profile).containsEntry("profileId", profileId.toString()).containsEntry("nickname", "小明");
        verify(dialogueService).openSession("K7M2P9XW4AQ", "DVC_OK", profileId);
    }

    @Test
    @DisplayName("session：deviceCode 缺失 → 400")
    void openSessionMissingDeviceCode() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        controller.openSession("DVC_OK", new DeviceDialogueController.SessionRequest(" ", null)))
                .isInstanceOf(com.mindsafe.common.exception.BizException.class);
    }

    @Test
    @DisplayName("renew：解析原始 body 的 deviceCode 并触发 HMAC 校验续期")
    void renewOk() throws Exception {
        String body = "{\"deviceCode\":\"K7M2P9XW4AQ\",\"sn\":\"BB-2026-000123\"}";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        when(deviceService.renewCredentials(eq("K7M2P9XW4AQ"), eq(body), eq("1000"), eq("nonce-1"), eq("sig-1")))
                .thenReturn(Map.of("deviceToken", "DVC_new", "deviceSecret", "new-secret"));

        var resp = controller.renew("1000", "nonce-1", "sig-1", request);

        assertThat(resp.code()).isEqualTo(0);
        assertThat(resp.data()).containsEntry("deviceToken", "DVC_new");
        verify(deviceService).renewCredentials("K7M2P9XW4AQ", body, "1000", "nonce-1", "sig-1");
    }

    @Test
    @DisplayName("renew：body 非法 JSON → 400")
    void renewMalformedBody() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContent("not-json".getBytes(StandardCharsets.UTF_8));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> controller.renew("1", "n", "s", request))
                .isInstanceOf(com.mindsafe.common.exception.BizException.class);
    }
}
