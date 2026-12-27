package com.mindsafe.service.toc;

import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.domain.entity.DeviceBinding;
import com.mindsafe.domain.entity.TocChildProfile;
import com.mindsafe.domain.mapper.DeviceBindingMapper;
import com.mindsafe.domain.mapper.DeviceMapper;
import com.mindsafe.domain.mapper.TocChildProfileMapper;
import com.mindsafe.service.device.DevicePreferenceService;
import com.mindsafe.service.device.DeviceService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * toC 设备绑定服务（doing/85 TOC-003，toC-AC-3；联动 doing/84 CFG-010）
 * <p>
 * 家庭账号绑定无屏终端：复用 DeviceService 全链路（验证码会话/双因子/状态翻转），
 * bind_type=FAMILY（V39 预留）+ bind_target_id=家庭账号 ID + student_id=孩子档案 ID（单孩绑定）。
 */
@Service
public class TocDeviceService {

    private final DeviceService deviceService;
    private final DeviceBindingMapper bindingMapper;
    private final DeviceMapper deviceMapper;
    private final TocChildProfileMapper childProfileMapper;
    /** 解绑时清理该家庭偏好（发布就绪加固：防跨家庭/隐私删除残留） */
    private final DevicePreferenceService preferenceService;

    public TocDeviceService(DeviceService deviceService, DeviceBindingMapper bindingMapper,
                            DeviceMapper deviceMapper, TocChildProfileMapper childProfileMapper,
                            DevicePreferenceService preferenceService) {
        this.deviceService = deviceService;
        this.bindingMapper = bindingMapper;
        this.deviceMapper = deviceMapper;
        this.childProfileMapper = childProfileMapper;
        this.preferenceService = preferenceService;
    }

    /** 发起绑定验证码会话（触发设备语音播报，TOC-003）。 */
    public Map<String, Object> createBindCode(String deviceCode, String operator) {
        return deviceService.createBindCode(deviceCode, operator);
    }

    /**
     * 家庭绑定：设备码 + 验证码（+ 可选孩子档案 studentId）。
     */
    public Map<String, Object> bind(UUID familyAccountId, String deviceCode, UUID profileId,
                                    String code, String operator) {
        // 归属校验：可选孩子档案必须属于当前家庭（防跨家庭默认孩子引用）
        if (profileId != null) {
            TocChildProfile profile = childProfileMapper.selectById(profileId);
            if (profile == null || !familyAccountId.equals(profile.getFamilyAccountId())) {
                throw new BizException(ErrorCode.FORBIDDEN, "孩子档案不属于当前家庭");
            }
        }
        return deviceService.bind(deviceCode, DeviceBinding.BIND_TYPE_FAMILY,
                familyAccountId, profileId, code, operator);
    }

    /** 家庭解绑（TOC-003 解绑流程）。AD-004：校验设备属于该家庭后才允许解绑。 */
    // TOC-UP-032：业务异常均在写操作前抛出；noRollbackFor 保持隐私删除删除单台失败设备继续执行的语义
    @Transactional(noRollbackFor = BizException.class)
    public Map<String, Object> unbind(UUID familyAccountId, String deviceCode, String operator) {
        requireFamilyDevice(familyAccountId, deviceCode);
        Map<String, Object> result = deviceService.unbind(deviceCode, operator);
        // 解绑后清理该家庭在该设备上的偏好，避免旧偏好被未绑定设备/下一家庭拉取
        preferenceService.deletePreferences(familyAccountId, deviceCode);
        return result;
    }

    /**
     * 家庭设备归属校验（AD-004）：设备存在且与该家庭存在 ACTIVE FAMILY 绑定；
     * 供解绑/偏好设置等家庭管理操作共用，防跨家庭越权。
     */
    public void requireFamilyDevice(UUID familyAccountId, String deviceCode) {
        com.mindsafe.domain.entity.Device device = deviceMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.mindsafe.domain.entity.Device>()
                        .eq(com.mindsafe.domain.entity.Device::getDeviceCode, deviceCode)
                        .last("LIMIT 1"));
        if (device == null) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "设备不存在");
        }
        long count = bindingMapper.selectCount(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<DeviceBinding>()
                        .eq(DeviceBinding::getDeviceId, device.getDeviceId())
                        .eq(DeviceBinding::getBindTargetId, familyAccountId)
                        .eq(DeviceBinding::getBindType, DeviceBinding.BIND_TYPE_FAMILY)
                        .eq(DeviceBinding::getStatus, DeviceBinding.STATUS_ACTIVE));
        if (count == 0) {
            throw new BizException(ErrorCode.FORBIDDEN, "该设备不属于当前家庭");
        }
    }

    /** 家庭设备列表（本人账号绑定，TOC-003/CFG-010 家庭视图）。 */
    public List<Map<String, Object>> listDevices(UUID familyAccountId) {
        return deviceService.listDevices(DeviceBinding.BIND_TYPE_FAMILY, familyAccountId);
    }

    /**
     * 家庭设备偏好保存（TOC-UP-041）：写入前校验家庭归属，写入后再次校验；
     * 若写入期间设备被并发解绑，清理刚写入的偏好并返回业务异常，避免解绑后残留孤儿偏好。
     */
    public Map<String, Object> setPreferences(UUID familyAccountId, String deviceCode,
                                              Integer volume, String voicePersona, String dialoguePref) {
        requireFamilyDevice(familyAccountId, deviceCode);
        Map<String, Object> result = preferenceService.setPreferences(
                familyAccountId, deviceCode, volume, voicePersona, dialoguePref);
        try {
            requireFamilyDevice(familyAccountId, deviceCode);
        } catch (BizException e) {
            // 写入期间设备被并发解绑：清理本次写入的偏好，防止解绑后残留孤儿偏好/跨家庭残留
            preferenceService.deletePreferences(familyAccountId, deviceCode);
            throw e;
        }
        return result;
    }
}
