package com.mindsafe.service.toc;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.common.tenant.TocTenant;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * toC 终端对话会话身份解析（doing/100 §4.3，DOC-129）。
 * <p>
 * 设备持有 X-Device-Token（DVC_ token）→ 校验 token → 解析 ACTIVE FAMILY 绑定
 * （bind_target_id=familyAccountId）→ 校验家庭账号 ACTIVE / 孩子档案归属 →
 * 幂等确保影子用户 + 监护人同意 → 返回孩子身份（由 Controller 签发 TOC 租户短期 accessToken）。
 * P0 无声纹：孩子由设备屏幕选择（profileId）或单孩自动 / 绑定默认 student_id 决定。
 */
@Service
public class DeviceDialogueService {

    private static final Logger log = LoggerFactory.getLogger(DeviceDialogueService.class);

    private final DeviceMapper deviceMapper;
    private final DeviceBindingMapper bindingMapper;
    private final TocFamilyAccountMapper tocFamilyAccountMapper;
    private final TocChildProfileMapper tocChildProfileMapper;
    private final DeviceSecurityService securityService;
    private final TocChildIdentityService identityService;
    private final AuditLogService auditLogService;

    public DeviceDialogueService(DeviceMapper deviceMapper,
                                 DeviceBindingMapper bindingMapper,
                                 TocFamilyAccountMapper tocFamilyAccountMapper,
                                 TocChildProfileMapper tocChildProfileMapper,
                                 DeviceSecurityService securityService,
                                 TocChildIdentityService identityService,
                                 AuditLogService auditLogService) {
        this.deviceMapper = deviceMapper;
        this.bindingMapper = bindingMapper;
        this.tocFamilyAccountMapper = tocFamilyAccountMapper;
        this.tocChildProfileMapper = tocChildProfileMapper;
        this.securityService = securityService;
        this.identityService = identityService;
        this.auditLogService = auditLogService;
    }

    /** 会话身份解析结果（profileId 即影子 users.user_id） */
    public record OpenSession(UUID profileId, String nickname, UUID familyAccountId) {
    }

    /**
     * 设备换取孩子会话身份（不直接签发 token；签发在 API 层完成）。
     */
    public OpenSession openSession(String deviceCode, String deviceToken, UUID requestedProfileId) {
        if (deviceCode == null || deviceCode.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "deviceCode 缺失");
        }
        Device device = deviceMapper.selectOne(new LambdaQueryWrapper<Device>()
                .eq(Device::getDeviceCode, deviceCode)
                .last("LIMIT 1"));
        if (device == null) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "设备不存在");
        }
        if (Device.STATUS_RETIRED.equals(device.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "设备已注销");
        }
        if (!securityService.validateToken(deviceToken, deviceCode)) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "设备凭证无效或已过期");
        }
        DeviceBinding familyBinding = bindingMapper.selectOne(new LambdaQueryWrapper<DeviceBinding>()
                .eq(DeviceBinding::getDeviceId, device.getDeviceId())
                .eq(DeviceBinding::getBindType, DeviceBinding.BIND_TYPE_FAMILY)
                .eq(DeviceBinding::getStatus, DeviceBinding.STATUS_ACTIVE)
                .orderByDesc(DeviceBinding::getBoundAt)
                .last("LIMIT 1"));
        if (familyBinding == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "设备未绑定家庭，请家长先完成绑定");
        }
        UUID familyAccountId = familyBinding.getBindTargetId();
        TocFamilyAccount account = tocFamilyAccountMapper.selectById(familyAccountId);
        if (account == null || !TocFamilyAccount.STATUS_ACTIVE.equals(account.getStatus())) {
            throw new BizException(ErrorCode.FORBIDDEN, "家庭账号不可用");
        }
        List<TocChildProfile> profiles = tocChildProfileMapper.selectList(
                new LambdaQueryWrapper<TocChildProfile>()
                        .eq(TocChildProfile::getFamilyAccountId, familyAccountId)
                        .orderByDesc(TocChildProfile::getCreatedAt));
        TocChildProfile chosen = chooseProfile(profiles, requestedProfileId, familyBinding.getStudentId());
        identityService.ensureForProfile(chosen);
        final UUID profileId = chosen.getProfileId();
        final UUID deviceId = device.getDeviceId();
        TenantContextHolder.callAsSystem(() -> {
            auditLogService.log(TocTenant.TENANT_ID, profileId, "TOC_DEVICE_LOGIN",
                    "device", deviceId, "deviceCode=" + deviceCode);
            return null;
        });
        log.info("toC 设备会话身份已解析: deviceCode={}, profileId={}", deviceCode, profileId);
        return new OpenSession(profileId, chosen.getNickname(), familyAccountId);
    }

    private TocChildProfile chooseProfile(List<TocChildProfile> profiles, UUID requestedProfileId,
                                          UUID defaultProfileId) {
        if (profiles == null || profiles.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请家长先创建孩子档案");
        }
        if (requestedProfileId != null) {
            return profiles.stream()
                    .filter(p -> requestedProfileId.equals(p.getProfileId()))
                    .findFirst()
                    .orElseThrow(() -> new BizException(ErrorCode.FORBIDDEN, "孩子档案不属于当前家庭"));
        }
        if (defaultProfileId != null) {
            TocChildProfile matched = profiles.stream()
                    .filter(p -> defaultProfileId.equals(p.getProfileId()))
                    .findFirst()
                    .orElse(null);
            if (matched != null) {
                return matched;
            }
        }
        if (profiles.size() == 1) {
            return profiles.get(0);
        }
        throw new BizException(ErrorCode.PARAM_INVALID, "请选择孩子");
    }
}
