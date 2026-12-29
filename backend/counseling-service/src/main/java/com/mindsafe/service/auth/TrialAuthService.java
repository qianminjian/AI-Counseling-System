package com.mindsafe.service.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.domain.entity.ConsentRecord;
import com.mindsafe.domain.entity.TrialInviteCode;
import com.mindsafe.domain.entity.User;
import com.mindsafe.domain.mapper.ConsentRecordMapper;
import com.mindsafe.domain.mapper.TrialInviteCodeMapper;
import com.mindsafe.domain.mapper.UserMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;

/**
 * 试用准入业务服务（邀请码校验 + 用户创建 + 同意留痕）
 * <p>
 * 试用租户固定 UUID：90000000-0000-0000-0000-000000000001
 * 当前生效告知同意版本：v0.1（对应 design/22 草稿）
 */
@Service
public class TrialAuthService {

    /** 试用租户固定 ID（V6 种子） */
    public static final UUID TRIAL_TENANT_ID =
            UUID.fromString("90000000-0000-0000-0000-000000000001");
    /** 试用学校固定 ID（V6 种子） */
    public static final UUID TRIAL_SCHOOL_ID =
            UUID.fromString("90000000-0000-0000-0000-000000000011");
    /** 当前生效的告知同意版本（与 design/22 一致） */
    public static final String CURRENT_CONSENT_VERSION = "v0.1";

    private final TrialInviteCodeMapper inviteCodeMapper;
    private final UserMapper userMapper;
    private final ConsentRecordMapper consentRecordMapper;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyService passwordPolicyService;
    private final TenantAccessGuard tenantAccessGuard;

    /**
     * 试运行开关：age<14 注册时自动写入监护人同意（跳过 SMS 闭环）。
     * 默认 false（fail-closed，PIPL §31：未成年人须真实监护人同意）；
     * 仅当部署显式配置 MINDSAFE_CONSENT_TRIAL_AUTO_GRANT=true 时才启用试用自动授予。
     */
    @org.springframework.beans.factory.annotation.Value("${mindsafe.consent.trial-auto-grant:false}")
    private boolean trialAutoGrantGuardianConsent;

    public TrialAuthService(TrialInviteCodeMapper inviteCodeMapper,
                            UserMapper userMapper,
                            ConsentRecordMapper consentRecordMapper,
                            PasswordEncoder passwordEncoder,
                            PasswordPolicyService passwordPolicyService,
                            TenantAccessGuard tenantAccessGuard) {
        this.inviteCodeMapper = inviteCodeMapper;
        this.userMapper = userMapper;
        this.consentRecordMapper = consentRecordMapper;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicyService = passwordPolicyService;
        this.tenantAccessGuard = tenantAccessGuard;
    }

    /**
     * 试用注册：校验邀请码 → 创建 trial_student → 同意留痕 → PIN 原子写入 → 返回用户
     *
     * @param inviteCode     邀请码
     * @param pseudonym      昵称（2-12 字）
     * @param age            年龄
     * @param role           体验者身份（家长/老师/其他，可选）
     * @param consentVersion 同意的告知同意版本号
     * @param pin            PIN 码（4-6 位数字，可为 null 表示暂不设置）
     * @return 创建的试用用户
     */
    @Transactional
    public User registerTrialUser(String inviteCode, String pseudonym, int age,
                                  String role, String gender, String consentVersion, String pin) {
        // 前置认证链路（无 JWT，无租户上下文）：显式声明系统作用域（M1-003 fail-fast 配套）
        return TenantContextHolder.callAsSystem(() ->
                doRegisterTrialUser(inviteCode, pseudonym, age, role, gender, consentVersion, pin));
    }

    private User doRegisterTrialUser(String inviteCode, String pseudonym, int age,
                                     String role, String gender, String consentVersion, String pin) {
        // 1. 校验告知同意版本
        if (!CURRENT_CONSENT_VERSION.equals(consentVersion)) {
            throw new BizException(ErrorCode.CONSENT_VERSION_MISMATCH);
        }

        // 2. 校验昵称
        validateNickname(pseudonym);

        // 3. 校验邀请码并原子消费一次（TOC-052：并发注册同一邀请码仅一个请求可消费成功；
        //    原「selectOne 校验 → 创建用户 → updateById(usedCount=读值+1)」两步非原子，
        //    并发可同时通过校验导致单次码多人使用/共享码超用与计数丢失更新）
        validateInviteCode(inviteCode);
        UUID userId = UUID.randomUUID();
        int consumed = inviteCodeMapper.consumeOne(TRIAL_TENANT_ID, inviteCode, userId, Instant.now());
        if (consumed != 1) {
            // 校验后已被并发请求抢先消费（单次码已绑定 / 共享码已达上限）
            throw new BizException(ErrorCode.INVITE_CODE_EXHAUSTED);
        }

        // 4. 创建 trial_student 用户（试用用户无密码，凭 JWT 会话访问）
        User user = new User();
        user.setUserId(userId);
        user.setTenantId(TRIAL_TENANT_ID);
        user.setSchoolId(TRIAL_SCHOOL_ID);
        user.setUserType("trial_student");
        user.setPseudonym(pseudonym);
        user.setStatus(User.STATUS_ACTIVE);
        user.setMustChangePassword(false);
        user.setGender(gender);
        user.setFamilyCode(generateFamilyCode());
        // PIN 原子写入：注册时一并设置，避免二次 API 中断导致半成品用户
        if (pin != null && pin.matches("\\d{4,6}")) {
            user.setPinHash(passwordEncoder.encode(pin));
            user.setPinSetAt(Instant.now());
        }
        user.setCreatedAt(Instant.now());
        user.setUpdatedAt(Instant.now());
        userMapper.insert(user);

        // 5. 同意留痕
        ConsentRecord consent = ConsentRecord.create(
                user.getUserId(), TRIAL_TENANT_ID, "trial_terms", consentVersion);
        consentRecordMapper.insert(consent);

        // 5.1 监护人同意（AUTH-040，PIPL §31：仅 age<14 需监护人同意；14+ 本人同意即生效）
        //     - age>=14：注册即写入记录（本人已勾选告知同意），否则 ChatController 门禁永久拦截
        //     - age<14 且试运行开关开（mindsafe.consent.trial-auto-grant=true）：自动写入，跳过 SMS
        //     - age<14 且开关关（生产）：不写入，由前端引导 /guardian-consent/request+confirm 走 SMS 闭环
        if (age >= 14 || trialAutoGrantGuardianConsent) {
            ConsentRecord guardianConsent = ConsentRecord.create(
                    user.getUserId(), TRIAL_TENANT_ID, "guardian_consent", "v1.0");
            consentRecordMapper.insert(guardianConsent);
        }

        // 邀请码计数/绑定已在步骤 3 原子消费（TOC-052）；后续插入异常时同一事务回滚释放消费

        return user;
    }

    /**
     * 修改密码（首次设密 / 常规改密）
     *
     * @param userId      用户 ID
     * @param oldPassword 旧密码
     * @param newPassword 新密码
     */
    @Transactional
    public void changePassword(UUID userId, String oldPassword, String newPassword) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "旧密码错误");
        }
        // AUTH-014：密码复杂度校验（≥8位 + 字母+数字）
        passwordPolicyService.validateComplexity(newPassword);

        User update = new User();
        update.setUserId(userId);
        update.setPasswordHash(passwordEncoder.encode(newPassword));
        update.setMustChangePassword(false);
        update.setPasswordChangedAt(Instant.now());
        update.setUpdatedAt(Instant.now());
        userMapper.updateById(update);
    }

    /**
     * 设置 PIN 码（注册后学生设置 4-6 位数字 PIN）
     */
    @Transactional
    public void setPin(UUID userId, String pin) {
        if (pin == null || !pin.matches("\\d{4,6}")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "PIN 码必须为 4-6 位数字");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        User update = new User();
        update.setUserId(userId);
        update.setPinHash(passwordEncoder.encode(pin));
        update.setPinSetAt(Instant.now());
        update.setUpdatedAt(Instant.now());
        userMapper.updateById(update);
    }

    /**
     * PIN 码登录（学生快捷登录）
     *
     * @param pseudonym 昵称
     * @param pin       4-6 位数字 PIN
     * @return 登录成功的用户
     */
    public User loginWithPin(String pseudonym, String pin) {
        // 前置认证链路（无 JWT，跨租户按昵称查用户）：显式声明系统作用域（M1-003 fail-fast 配套）
        return TenantContextHolder.callAsSystem(() -> doLoginWithPin(pseudonym, pin));
    }

    private User doLoginWithPin(String pseudonym, String pin) {
        // SEC-003：昵称无全局唯一约束，重名时拒绝登录（防 LIMIT 1 随机命中他人账号）
        // F-1：查询放宽至含 withdrawn（撤回同意冻结）——冻结账号须返回专属提示而非笼统的 PIN 错误
        java.util.List<User> candidates = userMapper.selectList(
                new LambdaQueryWrapper<User>()
                        .eq(User::getPseudonym, pseudonym)
        );
        if (candidates.size() > 1) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "昵称或 PIN 码错误");
        }
        User user = candidates.isEmpty() ? null : candidates.get(0);
        // F-1：撤回同意冻结账号 → 专属提示（PIPL §47 家长可撤回，需重新授权才可恢复）
        if (user != null && User.STATUS_WITHDRAWN.equals(user.getStatus())) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已冻结，请联系家长或学校重新授权");
        }
        if (user == null || user.getPinHash() == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "昵称或 PIN 码错误");
        }
        if (!passwordEncoder.matches(pin, user.getPinHash())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "昵称或 PIN 码错误");
        }
        // SEC-004：租户状态门禁——suspended/archived 租户禁止登录
        if (!tenantAccessGuard.isLoginAllowed(user.getTenantId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "学校账号暂时不可用，请联系管理员");
        }
        // 更新最后登录时间
        User update = new User();
        update.setUserId(user.getUserId());
        update.setLastLoginAt(Instant.now());
        userMapper.updateById(update);
        return user;
    }

    // ===== 内部方法 =====

    private void validateNickname(String pseudonym) {
        if (pseudonym == null || pseudonym.length() < 2 || pseudonym.length() > 12) {
            throw new BizException(ErrorCode.NICKNAME_INVALID);
        }
        // 简单敏感词过滤（MVP 级别，正式期可接入 SafetyKeywordLibrary）
        String lower = pseudonym.toLowerCase();
        String[] blocked = {"admin", "root", "system", "管理员", "系统"};
        for (String word : blocked) {
            if (lower.contains(word)) {
                throw new BizException(ErrorCode.NICKNAME_INVALID, "昵称含敏感词");
            }
        }
    }

    /**
     * 生成 6 位家庭码（大写字母+数字，去除易混淆字符 0/O/1/I/L）
     */
    private String generateFamilyCode() {
        String chars = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
        SecureRandom random = new SecureRandom();
        // 最多尝试 10 次避免碰撞
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 6; i++) {
                sb.append(chars.charAt(random.nextInt(chars.length())));
            }
            String code = sb.toString();
            // 检查唯一性
            Long count = userMapper.selectCount(
                    new LambdaQueryWrapper<User>()
                            .eq(User::getTenantId, TRIAL_TENANT_ID)
                            .eq(User::getFamilyCode, code)
            );
            if (count == 0) {
                return code;
            }
        }
        throw new BizException(ErrorCode.INTERNAL_ERROR, "家庭码生成失败，请重试");
    }

    private void validateInviteCode(String inviteCode) {
        TrialInviteCode code = inviteCodeMapper.selectOne(
                new LambdaQueryWrapper<TrialInviteCode>()
                        .eq(TrialInviteCode::getTenantId, TRIAL_TENANT_ID)
                        .eq(TrialInviteCode::getCode, inviteCode)
                        .last("LIMIT 1")
        );
        if (code == null
                || !TrialInviteCode.STATUS_ACTIVE.equals(code.getStatus())
                || (code.getExpiresAt() != null && Instant.now().isAfter(code.getExpiresAt()))
                || code.getBoundUserId() != null) {
            throw new BizException(ErrorCode.INVITE_CODE_INVALID);
        }
        if (code.getUsedCount() != null && code.getMaxUses() != null
                && code.getUsedCount() >= code.getMaxUses()) {
            throw new BizException(ErrorCode.INVITE_CODE_EXHAUSTED);
        }
    }
}
