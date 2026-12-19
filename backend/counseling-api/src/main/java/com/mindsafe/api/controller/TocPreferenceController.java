package com.mindsafe.api.controller;

import com.mindsafe.api.security.JwtAuthenticationFilter.TenantContext;
import com.mindsafe.api.security.SecuritySupport;
import com.mindsafe.common.dto.ApiResponse;
import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.service.device.DevicePreferenceService;
import com.mindsafe.service.toc.TocDeviceService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/**
 * toC 远程管理 API（doing/85 TOC-006，toC-AC-6）
 * <p>
 * 家长设置设备偏好（音量/音色/对话偏好），按家庭账号隔离；
 * 设备端拉取配置（/device/config/pull）时下发（软件侧生效，固件执行 NST-HW-02 二期）。
 */
@RestController
@RequestMapping("/api/v1/toc/devices/{deviceCode}/preferences")
public class TocPreferenceController {

    private final DevicePreferenceService preferenceService;
    private final TocDeviceService tocDeviceService;

    public TocPreferenceController(DevicePreferenceService preferenceService,
                                   TocDeviceService tocDeviceService) {
        this.preferenceService = preferenceService;
        this.tocDeviceService = tocDeviceService;
    }

    /** 查询设备偏好（先校验设备属于当前家庭，防跨家庭探测） */
    @GetMapping
    public ApiResponse<Map<String, Object>> get(Authentication auth, @PathVariable String deviceCode) {
        UUID familyAccountId = accountId(auth);
        tocDeviceService.requireFamilyDevice(familyAccountId, deviceCode);
        Map<String, Object> prefs = preferenceService.getPreferences(familyAccountId, deviceCode);
        if (prefs == null) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "该设备无偏好设置");
        }
        return ApiResponse.ok(prefs);
    }

    /** 设置设备偏好：body = {volume?, voicePersona?, dialoguePref?}（仅允许当前家庭已绑定设备） */
    @PutMapping
    public ApiResponse<Map<String, Object>> set(Authentication auth, @PathVariable String deviceCode,
                                                @RequestBody Map<String, Object> body) {
        if (body == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请求体不能为空");
        }
        UUID familyAccountId = accountId(auth);
        tocDeviceService.requireFamilyDevice(familyAccountId, deviceCode);
        Integer volume;
        try {
            volume = body.get("volume") == null ? null : Integer.parseInt(String.valueOf(body.get("volume")));
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "音量范围为 0-100");
        }
        String voicePersona = body.get("voicePersona") == null ? null : String.valueOf(body.get("voicePersona"));
        String dialoguePref = body.get("dialoguePref") == null ? null : String.valueOf(body.get("dialoguePref"));
        try {
            return ApiResponse.ok(preferenceService.setPreferences(
                    familyAccountId, deviceCode, volume, voicePersona, dialoguePref));
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, e.getMessage());
        }
    }

    private UUID accountId(Authentication auth) {
        TenantContext ctx = SecuritySupport.requireContext(auth);
        return ctx.userId();
    }
}
