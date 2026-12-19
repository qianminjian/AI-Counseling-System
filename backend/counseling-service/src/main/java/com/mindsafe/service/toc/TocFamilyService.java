package com.mindsafe.service.toc;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.domain.entity.TocChildProfile;
import com.mindsafe.domain.mapper.TocChildProfileMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * toC 家庭档案服务（doing/85 TOC-002，toC-AC-2；doing/100 §4.2 扩展）
 * <p>
 * 一账号多孩档案 CRUD，数据按 familyAccountId 严格隔离（查询/修改/删除均
 * 带归属校验，跨账号访问拒绝）。
 * 创建/更新/删除联动 toC 对话身份（影子用户 + 监护人同意）与对话数据擦除。
 */
@Service
public class TocFamilyService {

    private final TocChildProfileMapper profileMapper;
    private final TocChildIdentityService identityService;
    private final TocDataEraser dataEraser;

    public TocFamilyService(TocChildProfileMapper profileMapper,
                            TocChildIdentityService identityService,
                            TocDataEraser dataEraser) {
        this.profileMapper = profileMapper;
        this.identityService = identityService;
        this.dataEraser = dataEraser;
    }

    /** 档案列表（按 familyAccountId 隔离）。 */
    public List<TocChildProfile> listProfiles(UUID familyAccountId) {
        return profileMapper.selectList(
                new LambdaQueryWrapper<TocChildProfile>()
                        .eq(TocChildProfile::getFamilyAccountId, familyAccountId)
                        .orderByDesc(TocChildProfile::getCreatedAt));
    }

    /** 创建档案（P2-3，doing/97：入参类型化为 TocChildProfileCreateDTO，替代裸 Map；联动影子用户+同意） */
    @Transactional
    public TocChildProfile createProfile(UUID familyAccountId, TocChildProfileCreateDTO dto) {
        String nickname = dto.nickname();
        if (nickname == null || nickname.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "昵称必填");
        }
        TocChildProfile profile = new TocChildProfile();
        profile.setProfileId(UUID.randomUUID());
        profile.setFamilyAccountId(familyAccountId);
        profile.setNickname(nickname.trim());
        profile.setAge(dto.age());
        profile.setGender(dto.gender());
        profile.setInterests(dto.interests());
        Instant now = Instant.now();
        profile.setCreatedAt(now);
        profile.setUpdatedAt(now);
        profileMapper.insert(profile);
        identityService.ensureForProfile(profile);
        return profile;
    }

    /** 更新档案（归属校验：非本人档案拒绝；联动影子用户昵称/性别/年级同步）。 */
    @Transactional
    public TocChildProfile updateProfile(UUID familyAccountId, UUID profileId, Map<String, Object> body) {
        TocChildProfile profile = requireOwned(familyAccountId, profileId);
        String nickname = stringValue(body.get("nickname"));
        if (nickname != null && !nickname.isBlank()) {
            profile.setNickname(nickname.trim());
        }
        if (body.containsKey("age")) {
            profile.setAge(intValue(body.get("age")));
        }
        if (body.containsKey("gender")) {
            profile.setGender(stringValue(body.get("gender")));
        }
        if (body.containsKey("interests")) {
            profile.setInterests(stringValue(body.get("interests")));
        }
        profile.setUpdatedAt(Instant.now());
        profileMapper.updateById(profile);
        identityService.ensureForProfile(profile);
        return profile;
    }

    /** 删除档案（归属校验；先擦除该孩子的 toC 对话数据/影子用户/同意记录再删档案）。 */
    @Transactional
    public void deleteProfile(UUID familyAccountId, UUID profileId) {
        requireOwned(familyAccountId, profileId);
        dataEraser.eraseProfileData(profileId);
        profileMapper.deleteById(profileId);
    }

    /** 档案归属校验查询（供 toC 成长观察等只读能力复用；跨账号拒绝）。 */
    public TocChildProfile getOwnedProfile(UUID familyAccountId, UUID profileId) {
        return requireOwned(familyAccountId, profileId);
    }

    private TocChildProfile requireOwned(UUID familyAccountId, UUID profileId) {
        TocChildProfile profile = profileMapper.selectById(profileId);
        if (profile == null) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "档案不存在");
        }
        if (!familyAccountId.equals(profile.getFamilyAccountId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该档案");
        }
        return profile;
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Integer intValue(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
