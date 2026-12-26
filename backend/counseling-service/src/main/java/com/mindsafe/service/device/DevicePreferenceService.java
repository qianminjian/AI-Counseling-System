package com.mindsafe.service.device;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mindsafe.domain.entity.DevicePreference;
import com.mindsafe.domain.mapper.DevicePreferenceMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 设备偏好服务（TOC-006 远程管理软件侧，doing/85 §四）
 * <p>
 * 家长设置设备偏好（音量/音色/对话偏好），按 family_account_id 隔离；
 * 设备端拉取配置（pullConfig）时下发。真实固件执行属 NST-HW-02 二期。
 */
@Service
public class DevicePreferenceService {

    private final DevicePreferenceMapper preferenceMapper;

    public DevicePreferenceService(DevicePreferenceMapper preferenceMapper) {
        this.preferenceMapper = preferenceMapper;
    }

    /**
     * 查询设备偏好（家庭管理通道授权：调用方须已校验家庭-设备绑定）。
     * AD-005（2026-08-11）授权语义统一：偏好数据按 deviceCode 全局唯一（平台级表），
     * "谁的偏好"不变量 = 设备归属——两条读取路径的授权由调用通道保证：
     * 本方法=家庭通道（绑定校验），preferencesForPull=设备通道（DVC_ token，见 pullConfig）。
     */
    public Map<String, Object> getPreferences(UUID familyAccountId, String deviceCode) {
        DevicePreference pref = find(familyAccountId, deviceCode);
        if (pref == null) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("deviceCode", deviceCode);
        result.put("volume", pref.getVolume());
        result.put("voicePersona", pref.getVoicePersona());
        result.put("dialoguePref", pref.getDialoguePref());
        return result;
    }

    /**
     * 设置偏好（家庭归属 upsert）：音量 0-100 校验 + 字符串长度校验（发布就绪加固：
     * 超长字段直接 400，避免落库超列长 500；音色语义合法性由 VoicePersonaResolver 兜底）。
     */
    public Map<String, Object> setPreferences(UUID familyAccountId, String deviceCode,
                                              Integer volume, String voicePersona, String dialoguePref) {
        if (volume != null && (volume < 0 || volume > 100)) {
            throw new IllegalArgumentException("音量范围为 0-100");
        }
        String persona = normalizeText(voicePersona);
        if (persona != null && persona.length() > 32) {
            throw new IllegalArgumentException("音色标识不能超过 32 个字符");
        }
        String dialogue = normalizeText(dialoguePref);
        if (dialogue != null && dialogue.length() > 64) {
            throw new IllegalArgumentException("对话偏好不能超过 64 个字符");
        }
        DevicePreference pref = find(familyAccountId, deviceCode);
        Instant now = Instant.now();
        if (pref == null) {
            pref = new DevicePreference();
            pref.setPrefId(UUID.randomUUID());
            pref.setDeviceCode(deviceCode);
            pref.setFamilyAccountId(familyAccountId);
            pref.setVolume(volume);
            pref.setVoicePersona(persona);
            pref.setDialoguePref(dialogue);
            pref.setUpdatedAt(now);
            try {
                preferenceMapper.insert(pref);
            } catch (DuplicateKeyException dup) {
                // TOC-UP-025：并发首次保存撞唯一约束 uk_device_prefs_family → 回查并发创建行并转为更新，
                // 避免用户看到 500 或重试后残留旧值。
                DevicePreference concurrent = find(familyAccountId, deviceCode);
                if (concurrent == null) {
                    throw dup;
                }
                pref = concurrent;
                pref.setVolume(volume);
                pref.setVoicePersona(persona);
                pref.setDialoguePref(dialogue);
                pref.setUpdatedAt(now);
                preferenceMapper.updatePreferenceFields(pref.getPrefId(), familyAccountId, deviceCode,
                        pref.getVolume(), pref.getVoicePersona(), pref.getDialoguePref(), pref.getUpdatedAt());
            }
        } else {
            pref.setVolume(volume);
            pref.setVoicePersona(persona);
            pref.setDialoguePref(dialogue);
            pref.setUpdatedAt(now);
            // TOC-UP-021：显式 SET 允许清空可选偏好（updateById 默认 NOT_NULL 会跳过 null）
            preferenceMapper.updatePreferenceFields(pref.getPrefId(), familyAccountId, deviceCode,
                    pref.getVolume(), pref.getVoicePersona(), pref.getDialoguePref(), pref.getUpdatedAt());
        }
        return getPreferences(familyAccountId, deviceCode);
    }

    /** 解绑/删除时清理该家庭在该设备的偏好（防跨家庭复用与隐私删除残留）。 */
    public void deletePreferences(UUID familyAccountId, String deviceCode) {
        if (familyAccountId == null || deviceCode == null) {
            return;
        }
        preferenceMapper.delete(new LambdaQueryWrapper<DevicePreference>()
                .eq(DevicePreference::getFamilyAccountId, familyAccountId)
                .eq(DevicePreference::getDeviceCode, deviceCode));
    }

    /** 隐私删除全部数据时清理该家庭在所有设备的偏好（含解绑失败设备）。 */
    public int deleteByFamilyAccount(UUID familyAccountId) {
        if (familyAccountId == null) {
            return 0;
        }
        Integer deleted = preferenceMapper.delete(new LambdaQueryWrapper<DevicePreference>()
                .eq(DevicePreference::getFamilyAccountId, familyAccountId));
        return deleted == null ? 0 : deleted;
    }

    /**
     * 设备配置拉取下发用（DeviceService.pullConfig 调用）。
     * 发布就绪加固（2026-12-20）：必须按「当前 ACTIVE FAMILY 绑定家庭」双条件查询，
     * 不再按 deviceCode 全局查首行——修复解绑/隐私删除后旧偏好被匿名或下一家庭拉取到的跨家庭泄漏。
     */
    public Map<String, Object> preferencesForPull(String deviceCode, UUID familyAccountId) {
        if (deviceCode == null || familyAccountId == null) {
            return null;
        }
        DevicePreference pref = preferenceMapper.selectOne(
                new LambdaQueryWrapper<DevicePreference>()
                        .eq(DevicePreference::getDeviceCode, deviceCode)
                        .eq(DevicePreference::getFamilyAccountId, familyAccountId)
                        .last("LIMIT 1"));
        if (pref == null) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("volume", pref.getVolume());
        result.put("voicePersona", pref.getVoicePersona());
        result.put("dialoguePref", pref.getDialoguePref());
        return result;
    }

    private static String normalizeText(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private DevicePreference find(UUID familyAccountId, String deviceCode) {
        return preferenceMapper.selectOne(
                new LambdaQueryWrapper<DevicePreference>()
                        .eq(DevicePreference::getFamilyAccountId, familyAccountId)
                        .eq(DevicePreference::getDeviceCode, deviceCode)
                        .last("LIMIT 1"));
    }
}
