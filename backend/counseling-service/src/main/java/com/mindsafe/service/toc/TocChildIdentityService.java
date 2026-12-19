package com.mindsafe.service.toc;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.domain.entity.ConsentRecord;
import com.mindsafe.domain.entity.TocChildProfile;
import com.mindsafe.domain.entity.User;
import com.mindsafe.domain.mapper.ConsentRecordMapper;
import com.mindsafe.domain.mapper.UserMapper;
import com.mindsafe.service.audit.AuditLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

/**
 * toC 孩子对话身份同步（doing/100 §4.2，DOC-129）。
 * <p>
 * toC 孩子档案（toc_child_profiles）本身不是 users 账号；为复用租户隔离的对话引擎，
 * 为每个孩子档案维护一条影子用户（user_id = profile_id, tenant_id = TOC）与监护人同意记录
 * （consent_records, guardian_consent, 版本 toc-v1.0）。幂等：创建/更新/首次设备会话均可调用。
 * <p>
 * 影子用户不设置 password_hash / pin_hash / family_code，不可通过密码/PIN 登录；
 * 所有写入在系统作用域下显式声明 tenantId=TOC，避免 toC 家长 token（tenantId=null）
 * 触发租户行隔离 fail-fast。
 */
@Service
public class TocChildIdentityService {

    private static final Logger log = LoggerFactory.getLogger(TocChildIdentityService.class);

    private final UserMapper userMapper;
    private final ConsentRecordMapper consentRecordMapper;
    private final AuditLogService auditLogService;

    public TocChildIdentityService(UserMapper userMapper,
                                   ConsentRecordMapper consentRecordMapper,
                                   AuditLogService auditLogService) {
        this.userMapper = userMapper;
        this.consentRecordMapper = consentRecordMapper;
        this.auditLogService = auditLogService;
    }

    /**
     * 幂等确保孩子档案拥有影子 users 记录 + 监护人同意记录，并同步昵称/性别/年级。
     */
    public void ensureForProfile(TocChildProfile profile) {
        if (profile == null || profile.getProfileId() == null) {
            return;
        }
        TenantContextHolder.callAsSystem(() -> {
            ensureInternal(profile);
            return null;
        });
    }

    private void ensureInternal(TocChildProfile profile) {
        UUID profileId = profile.getProfileId();
        Instant now = Instant.now();
        User existing = userMapper.selectById(profileId);
        if (existing == null) {
            User user = new User();
            user.setUserId(profileId);
            user.setTenantId(TocTenant.TENANT_ID);
            user.setUserType(User.USER_TYPE_STUDENT);
            user.setPseudonym(profile.getNickname());
            user.setGender(mapGender(profile.getGender()));
            user.setGradeCode(mapGrade(profile.getAge()));
            user.setStatus(User.STATUS_ACTIVE);
            user.setCreatedAt(now);
            user.setUpdatedAt(now);
            userMapper.insert(user);
            log.info("toC 影子用户已创建: profileId={}", profileId);
        } else {
            if (!TocTenant.TENANT_ID.equals(existing.getTenantId())) {
                throw new IllegalStateException("孩子档案 ID 与现有非 toC 用户冲突: " + profileId);
            }
            // 显式 SET（含 null）：MyBatis-Plus updateById 默认跳过 null 字段，性别改为「未指定」时
            // 无法清空旧值；UserMapper.updateTocShadowProfile 显式带 tenant_id 双条件防跨租户误改
            userMapper.updateTocShadowProfile(profileId, TocTenant.TENANT_ID, profile.getNickname(),
                    mapGender(profile.getGender()), mapGrade(profile.getAge()), now);
        }

        Long consentCount = consentRecordMapper.selectCount(new LambdaQueryWrapper<ConsentRecord>()
                .eq(ConsentRecord::getUserId, profileId)
                .eq(ConsentRecord::getTenantId, TocTenant.TENANT_ID)
                .eq(ConsentRecord::getConsentType, TocTenant.CONSENT_TYPE));
        if (consentCount == null || consentCount == 0) {
            consentRecordMapper.insert(ConsentRecord.create(profileId, TocTenant.TENANT_ID,
                    TocTenant.CONSENT_TYPE, TocTenant.CONSENT_VERSION));
            auditLogService.log(TocTenant.TENANT_ID, profileId, "TOC_CONSENT_RECORDED",
                    "toc_child_profile", profileId,
                    "toC 家长创建/绑定孩子档案即视为监护人同意（版本 " + TocTenant.CONSENT_VERSION + "）");
            log.info("toC 监护人同意记录已创建: profileId={}, version={}", profileId, TocTenant.CONSENT_VERSION);
        }
    }

    /** toC 档案性别（MALE/FEMALE/UNSPECIFIED）→ users.gender（male/female/null） */
    public static String mapGender(String profileGender) {
        if (profileGender == null) {
            return null;
        }
        return switch (profileGender.trim().toUpperCase()) {
            case "MALE" -> "male";
            case "FEMALE" -> "female";
            default -> null;
        };
    }

    /** toC 档案年龄 → 小学年级（6→1 … 12→6；缺失/越界回落 4，对齐 ConversationUtils.parseGradeCode 默认） */
    public static String mapGrade(Integer age) {
        if (age == null) {
            return "4";
        }
        int grade = Math.max(1, Math.min(6, age - 5));
        return String.valueOf(grade);
    }
}
