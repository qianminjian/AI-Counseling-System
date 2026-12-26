package com.mindsafe.service.device;

import com.mindsafe.domain.entity.DevicePreference;
import com.mindsafe.domain.mapper.DevicePreferenceMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DevicePreferenceService 测试（doing/85 TOC-006）
 * 覆盖：查询（家庭隔离）、设置（upsert + 音量范围校验）、设备配置下发（preferencesForPull）。
 */
class DevicePreferenceServiceTest {

    private DevicePreferenceMapper preferenceMapper;
    private DevicePreferenceService service;

    private final UUID familyAccountId = UUID.randomUUID();
    private final String deviceCode = "K7M2P9XW4AQ";

    @BeforeEach
    void setUp() {
        preferenceMapper = mock(DevicePreferenceMapper.class);
        service = new DevicePreferenceService(preferenceMapper);
    }

    @Test
    @DisplayName("get：无偏好返回 null（家庭隔离查询）")
    void getNone() {
        when(preferenceMapper.selectOne(any())).thenReturn(null);
        assertThat(service.getPreferences(familyAccountId, deviceCode)).isNull();
    }

    @Test
    @DisplayName("set：新建设备偏好（upsert insert）")
    void setCreates() {
        // 连续 stub：第一次 find=null（判断新建）→ insert 后回查返回已建记录
        DevicePreference inserted = new DevicePreference();
        inserted.setPrefId(UUID.randomUUID());
        inserted.setDeviceCode(deviceCode);
        inserted.setFamilyAccountId(familyAccountId);
        inserted.setVolume(60);
        inserted.setVoicePersona("qingyu");
        when(preferenceMapper.selectOne(any())).thenReturn(null, inserted);
        var result = service.setPreferences(familyAccountId, deviceCode, 60, "qingyu", "gentle");
        assertThat(result.get("volume")).isEqualTo(60);
        assertThat(result.get("voicePersona")).isEqualTo("qingyu");
        verify(preferenceMapper).insert(any(DevicePreference.class));
    }

    @Test
    @DisplayName("set：音量越界拒绝")
    void setInvalidVolume() {
        assertThatThrownBy(() -> service.setPreferences(familyAccountId, deviceCode, 150, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("0-100");
    }

    @Test
    @DisplayName("TOC-UP-025 set：并发首次创建撞唯一约束 → 回查并更新而非 500")
    void setRecoversFromConcurrentInsert() {
        DevicePreference concurrent = new DevicePreference();
        concurrent.setPrefId(UUID.randomUUID());
        concurrent.setDeviceCode(deviceCode);
        concurrent.setFamilyAccountId(familyAccountId);
        // 首次 find=null（走 insert）→ 撞唯一约束后回查得到并发创建行 → 返回前 getPreferences 再查
        when(preferenceMapper.selectOne(any())).thenReturn(null, concurrent, concurrent);
        when(preferenceMapper.insert(any(DevicePreference.class)))
                .thenThrow(new DuplicateKeyException("uk_device_prefs_family"));

        Map<String, Object> result = service.setPreferences(familyAccountId, deviceCode, 80, "bobo", "gentle");

        assertThat(result.get("volume")).isEqualTo(80);
        assertThat(result.get("voicePersona")).isEqualTo("bobo");
        assertThat(result.get("dialoguePref")).isEqualTo("gentle");
        verify(preferenceMapper).updatePreferenceFields(eq(concurrent.getPrefId()), eq(familyAccountId),
                eq(deviceCode), eq(80), eq("bobo"), eq("gentle"), any(Instant.class));
    }

    @Test
    @DisplayName("set：已存在则更新（upsert update）")
    void setUpdates() {
        DevicePreference existing = new DevicePreference();
        existing.setPrefId(UUID.randomUUID());
        existing.setDeviceCode(deviceCode);
        existing.setFamilyAccountId(familyAccountId);
        when(preferenceMapper.selectOne(any())).thenReturn(existing);

        service.setPreferences(familyAccountId, deviceCode, 30, "xiaobobo", null);

        assertThat(existing.getVolume()).isEqualTo(30);
        assertThat(existing.getVoicePersona()).isEqualTo("xiaobobo");
        verify(preferenceMapper).updatePreferenceFields(eq(existing.getPrefId()), eq(familyAccountId),
                eq(deviceCode), eq(30), eq("xiaobobo"), isNull(), any(Instant.class));
        verify(preferenceMapper, never()).updateById(any(DevicePreference.class));
    }

    @Test
    @DisplayName("TOC-UP-021 set：更新偏好显式 SET 允许置 null（清空可选偏好持久化）")
    void setUpdatesClearsOptionalFields() {
        DevicePreference existing = new DevicePreference();
        existing.setPrefId(UUID.randomUUID());
        existing.setDeviceCode(deviceCode);
        existing.setFamilyAccountId(familyAccountId);
        existing.setVolume(60);
        existing.setVoicePersona("xiaoxing");
        existing.setDialoguePref("gentle");
        when(preferenceMapper.selectOne(any())).thenReturn(existing);

        service.setPreferences(familyAccountId, deviceCode, 60, null, "");

        assertThat(existing.getVoicePersona()).isNull();
        assertThat(existing.getDialoguePref()).isNull();
        verify(preferenceMapper).updatePreferenceFields(eq(existing.getPrefId()), eq(familyAccountId),
                eq(deviceCode), eq(60), isNull(), isNull(), any(Instant.class));
        verify(preferenceMapper, never()).updateById(any(DevicePreference.class));
    }

    @Test
    @DisplayName("preferencesForPull：设备配置下发按 deviceCode + ACTIVE 家庭双条件查询")
    void preferencesForPullOk() {
        DevicePreference existing = new DevicePreference();
        existing.setVolume(50);
        existing.setVoicePersona("qingyu");
        when(preferenceMapper.selectOne(any())).thenReturn(existing);

        Map<String, Object> prefs = service.preferencesForPull(deviceCode, familyAccountId);

        assertThat(prefs.get("volume")).isEqualTo(50);
        assertThat(prefs.get("voicePersona")).isEqualTo("qingyu");
    }

    @Test
    @DisplayName("发布就绪加固：preferencesForPull 缺失家庭/设备返回 null（不按设备码全局泄漏）")
    void preferencesForPullRequiresFamily() {
        assertThat(service.preferencesForPull(deviceCode, null)).isNull();
        assertThat(service.preferencesForPull(null, familyAccountId)).isNull();
    }

    @Test
    @DisplayName("发布就绪加固：超长 voicePersona/dialoguePref 拒绝（防数据库 500）")
    void setRejectsOverlongText() {
        assertThatThrownBy(() -> service.setPreferences(familyAccountId, deviceCode, 50, "x".repeat(33), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("32");
        assertThatThrownBy(() -> service.setPreferences(familyAccountId, deviceCode, 50, null, "y".repeat(65)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("64");
    }

    @Test
    @DisplayName("发布就绪加固：解绑/隐私删除清理家庭设备偏好")
    void deletePreferences() {
        service.deletePreferences(familyAccountId, deviceCode);
        service.deleteByFamilyAccount(familyAccountId);
        verify(preferenceMapper, org.mockito.Mockito.times(2)).delete(any());
    }
}
