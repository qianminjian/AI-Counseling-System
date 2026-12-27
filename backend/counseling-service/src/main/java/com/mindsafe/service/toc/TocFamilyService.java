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
        if (dto == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请求体不能为空");
        }
        String nickname = requireNickname(dto.nickname());
        validateAge(dto.age());
        String gender = normalizeGender(dto.gender());
        String interests = validateInterests(dto.interests());
        TocChildProfile profile = new TocChildProfile();
        profile.setProfileId(UUID.randomUUID());
        profile.setFamilyAccountId(familyAccountId);
        profile.setNickname(nickname);
        profile.setAge(dto.age());
        profile.setGender(gender);
        profile.setInterests(interests);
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
        if (body == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请求体不能为空");
        }
        if (body.containsKey("nickname")) {
            profile.setNickname(requireNickname(stringValue(body.get("nickname"))));
        }
        if (body.containsKey("age")) {
            Integer age = parseAge(body.get("age"));
            validateAge(age);
            profile.setAge(age);
        }
        if (body.containsKey("gender")) {
            profile.setGender(normalizeGender(stringValue(body.get("gender"))));
        }
        if (body.containsKey("interests")) {
            profile.setInterests(validateInterests(stringValue(body.get("interests"))));
        }
        profile.setUpdatedAt(Instant.now());
        // TOC-UP-015：显式 SET 允许清空可选字段（updateById 默认 NOT_NULL 会跳过 null）
        int updated = profileMapper.updateProfileFields(profile.getProfileId(), familyAccountId,
                profile.getNickname(), profile.getAge(), profile.getGender(), profile.getInterests(),
                profile.getUpdatedAt());
        // TOC-UP-034：读取后档案被并发删除时更新影响 0 行，直接报不存在并跳过影子身份重建（防孤儿影子用户/同意记录）
        if (updated == 0) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "档案不存在或已删除");
        }
        identityService.ensureForProfile(profile);
        return profile;
    }

    // ===== 发布就绪加固（2026-12-20）：入参边界校验（避免落库超列长/非法值 500） =====

    private static String requireNickname(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "昵称必填");
        }
        String nickname = raw.trim();
        if (nickname.length() > 50) {
            throw new BizException(ErrorCode.PARAM_INVALID, "昵称不能超过 50 个字符");
        }
        return nickname;
    }

    private static void validateAge(Integer age) {
        if (age != null && (age < 1 || age > 18)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "年龄需在 1-18 之间");
        }
    }

    private static Integer parseAge(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            // TOC-UP-026：拒绝小数截断与超 int 范围回绕（如 5.9 原被截为 5、4294967297 回绕为 1）
            if (number instanceof Double || number instanceof Float) {
                double d = number.doubleValue();
                if (Double.isNaN(d) || Double.isInfinite(d) || d != Math.rint(d)) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "年龄格式不正确");
                }
                if (d < Integer.MIN_VALUE || d > Integer.MAX_VALUE) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "年龄需在 1-18 之间");
                }
                return requireAgeRange((int) d);
            }
            if (number instanceof java.math.BigDecimal decimal) {
                if (decimal.stripTrailingZeros().scale() > 0) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "年龄格式不正确");
                }
                try {
                    return requireAgeRange(decimal.intValueExact());
                } catch (ArithmeticException e) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "年龄需在 1-18 之间");
                }
            }
            if (number instanceof java.math.BigInteger integer) {
                try {
                    return requireAgeRange(integer.intValueExact());
                } catch (ArithmeticException e) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "年龄需在 1-18 之间");
                }
            }
            long l = number.longValue();
            if (l < Integer.MIN_VALUE || l > Integer.MAX_VALUE) {
                throw new BizException(ErrorCode.PARAM_INVALID, "年龄需在 1-18 之间");
            }
            return requireAgeRange((int) l);
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return requireAgeRange(Integer.parseInt(text));
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "年龄格式不正确");
        }
    }

    private static Integer requireAgeRange(int age) {
        validateAge(age);
        return age;
    }

    private static String normalizeGender(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase();
        return switch (normalized) {
            case "MALE", "FEMALE", "UNSPECIFIED" -> normalized;
            default -> throw new BizException(ErrorCode.PARAM_INVALID, "性别取值不合法（MALE/FEMALE/UNSPECIFIED）");
        };
    }

    private static String validateInterests(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > 500) {
            throw new BizException(ErrorCode.PARAM_INVALID, "兴趣内容不能超过 500 个字符");
        }
        return trimmed;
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
}
