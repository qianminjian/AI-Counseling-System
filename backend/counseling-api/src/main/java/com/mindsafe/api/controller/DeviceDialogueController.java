package com.mindsafe.api.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mindsafe.api.security.JwtTokenProvider;
import com.mindsafe.common.dto.ApiResponse;
import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.domain.entity.User;
import com.mindsafe.service.device.DeviceService;
import com.mindsafe.service.toc.DeviceDialogueService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * toC 终端对话入口 API（doing/100 §4.3，DOC-129）。
 * <p>
 * 设备端免 JWT（走 X-Device-Token 设备凭证，路径在 RouteCatalog.PUBLIC_PATTERNS 白名单）：
 * - POST /api/v1/device/dialogue/session：设备换取孩子会话 identity（签发 TOC 租户 2h accessToken，仅 access）
 * - POST /api/v1/device/report/renew：设备 token 过期后以 deviceSecret HMAC 签名自愈续期
 */
@RestController
@RequestMapping("/api/v1/device")
public class DeviceDialogueController {

    private final DeviceDialogueService dialogueService;
    private final DeviceService deviceService;
    private final JwtTokenProvider jwtTokenProvider;
    private final ObjectMapper objectMapper;

    public DeviceDialogueController(DeviceDialogueService dialogueService,
                                    DeviceService deviceService,
                                    JwtTokenProvider jwtTokenProvider,
                                    ObjectMapper objectMapper) {
        this.dialogueService = dialogueService;
        this.deviceService = deviceService;
        this.jwtTokenProvider = jwtTokenProvider;
        this.objectMapper = objectMapper;
    }

    /** 设备换取孩子会话身份（profileId 可选：单孩自动 / 多孩由设备选择传入） */
    @PostMapping("/dialogue/session")
    public ApiResponse<Map<String, Object>> openSession(
            @RequestHeader(value = "X-Device-Token", required = false) String deviceToken,
            @RequestBody SessionRequest body) {
        if (body == null || body.deviceCode() == null || body.deviceCode().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "deviceCode 缺失");
        }
        DeviceDialogueService.OpenSession session =
                dialogueService.openSession(body.deviceCode().trim(), deviceToken, body.profileId());
        String accessToken = jwtTokenProvider.generateToken(
                session.profileId(), User.USER_TYPE_STUDENT, TocTenant.TENANT_ID);
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("profileId", session.profileId().toString());
        profile.put("nickname", session.nickname());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", session.profileId().toString());
        data.put("displayName", session.nickname());
        data.put("accessToken", accessToken);
        data.put("expiresInSeconds", jwtTokenProvider.getAccessExpirationSeconds());
        data.put("profile", profile);
        return ApiResponse.ok(data);
    }

    /** 设备凭证续期（HMAC-SHA256 签名证明持有 deviceSecret，校验通过轮换 token/secret） */
    @PostMapping("/report/renew")
    public ApiResponse<Map<String, Object>> renew(
            @RequestHeader(value = "X-Device-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-Device-Nonce", required = false) String nonce,
            @RequestHeader(value = "X-Device-Signature", required = false) String signature,
            HttpServletRequest request) throws IOException {
        String rawBody = new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String deviceCode;
        try {
            JsonNode node = objectMapper.readTree(rawBody);
            deviceCode = node.path("deviceCode").asText(null);
        } catch (Exception e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请求体格式错误");
        }
        if (deviceCode == null || deviceCode.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "deviceCode 缺失");
        }
        return ApiResponse.ok(deviceService.renewCredentials(
                deviceCode.trim(), rawBody, timestamp, nonce, signature));
    }

    /** 会话身份请求：profileId 可选 */
    public record SessionRequest(String deviceCode, UUID profileId) {
    }
}
