package com.mindsafe.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mindsafe.domain.entity.DevicePreference;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.UUID;

/** 设备偏好 Mapper（V43，平台级表） */
public interface DevicePreferenceMapper extends BaseMapper<DevicePreference> {

    /**
     * 偏好更新（TOC-UP-021）：显式 SET 允许 volume/voice_persona/dialogue_pref 置 null
     * （MyBatis-Plus updateById 默认 NOT_NULL 策略会跳过 null，清空可选偏好后旧值残留）。
     * WHERE 带 pref_id + family_account_id + device_code 归属条件防跨家庭误改。
     */
    @Update("UPDATE tenant_template.device_preferences SET volume = #{volume}, voice_persona = #{voicePersona}, "
            + "dialogue_pref = #{dialoguePref}, updated_at = #{updatedAt} "
            + "WHERE pref_id = #{prefId} AND family_account_id = #{familyAccountId} AND device_code = #{deviceCode}")
    int updatePreferenceFields(@Param("prefId") UUID prefId,
                               @Param("familyAccountId") UUID familyAccountId,
                               @Param("deviceCode") String deviceCode,
                               @Param("volume") Integer volume,
                               @Param("voicePersona") String voicePersona,
                               @Param("dialoguePref") String dialoguePref,
                               @Param("updatedAt") Instant updatedAt);
}
