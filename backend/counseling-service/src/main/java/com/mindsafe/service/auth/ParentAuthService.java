package com.mindsafe.service.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.domain.entity.ParentAccount;
import com.mindsafe.domain.entity.ParentStudentLink;
import com.mindsafe.domain.entity.User;
import com.mindsafe.domain.mapper.ParentAccountMapper;
import com.mindsafe.domain.mapper.ParentStudentLinkMapper;
import com.mindsafe.domain.mapper.UserMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 家长认证服务（FAM-003/004）
 * <p>
 * 注册：家庭码 + 手机号 + 密码 + 关系 → 创建家长账号 + 绑定学生
 * 登录：手机号 + 密码 → 签发 JWT
 */
@Service
public class ParentAuthService {

    private final ParentAccountMapper parentAccountMapper;
    private final ParentStudentLinkMapper parentStudentLinkMapper;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final LoginLockoutService lockoutService;
    /** S-001（doing/93）：家长登录租户门禁（SEC-004 补齐） */
    private final TenantAccessGuard tenantAccessGuard;

    public ParentAuthService(ParentAccountMapper parentAccountMapper,
                             ParentStudentLinkMapper parentStudentLinkMapper,
                             UserMapper userMapper,
                             PasswordEncoder passwordEncoder,
                             LoginLockoutService lockoutService,
                             TenantAccessGuard tenantAccessGuard) {
        this.parentAccountMapper = parentAccountMapper;
        this.parentStudentLinkMapper = parentStudentLinkMapper;
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.lockoutService = lockoutService;
        this.tenantAccessGuard = tenantAccessGuard;
    }

    /**
     * 家长注册：家庭码 + 手机号 + 密码 + 关系
     *
     * @return 创建的家长账号
     */
    @Transactional
    public ParentAccount register(String familyCode, String phone, String password, String relation) {
        // 前置认证链路（无 JWT，家庭码跨租户找学生）：显式声明系统作用域（M1-003 fail-fast 配套）
        return TenantContextHolder.callAsSystem(() -> doRegister(familyCode, phone, password, relation));
    }

    private ParentAccount doRegister(String familyCode, String phone, String password, String relation) {
        // 1. 校验手机号格式
        if (phone == null || !phone.matches("^1[3-9]\\d{9}$")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "手机号格式不正确");
        }

        // 2. 校验密码强度（≥6位，MVP 简化）
        if (password == null || password.length() < 6) {
            throw new BizException(ErrorCode.PARAM_INVALID, "密码至少 6 位");
        }

        // 3. 校验家庭码 → 找到学生（家庭码全局唯一，学生所属租户即家长租户）
        User student = userMapper.selectOne(
                new LambdaQueryWrapper<User>()
                        .eq(User::getFamilyCode, familyCode != null ? familyCode.toUpperCase() : "")
                        .eq(User::getStatus, User.STATUS_ACTIVE)
                        .last("LIMIT 1")
        );
        if (student == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "家庭码无效，请核对后重试");
        }
        // 家长租户由家庭码关联的学生动态推导，不再硬编码
        UUID tenantId = student.getTenantId();

        // 4. 检查手机号是否已注册（限该租户内）
        ParentAccount existing = parentAccountMapper.selectOne(
                new LambdaQueryWrapper<ParentAccount>()
                        .eq(ParentAccount::getTenantId, tenantId)
                        .eq(ParentAccount::getPhone, phone)
                        .last("LIMIT 1")
        );
        if (existing != null) {
            // TOC-UP-048：已注册手机号追加绑定新孩子前必须校验原密码——否则仅凭同租户任一家庭码 +
            // 已注册手机号 + 任意密码即可注册取得该既有家长账号 token（账号接管）。合法多孩场景使用原密码即可。
            if (!passwordEncoder.matches(password, existing.getPasswordHash())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "该手机号已注册，请输入原密码；如忘记密码请联系学校重置");
            }
            // 已注册：检查是否已绑定该学生，未绑定则追加绑定
            ParentStudentLink existLink = parentStudentLinkMapper.selectOne(
                    new LambdaQueryWrapper<ParentStudentLink>()
                            .eq(ParentStudentLink::getParentId, existing.getParentId())
                            .eq(ParentStudentLink::getStudentUserId, student.getUserId())
                            .last("LIMIT 1")
            );
            if (existLink != null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "该手机号已绑定此学生，请直接登录");
            }
            // 追加绑定
            try {
                createLink(existing.getParentId(), student.getUserId(), relation, tenantId);
            } catch (DuplicateKeyException dup) {
                // TOC-UP-048：并发重复绑定同一学生撞唯一约束 uq_parent_student → 转业务错误（原落 500）
                throw new BizException(ErrorCode.PARAM_INVALID, "该手机号已绑定此学生，请直接登录");
            }
            return existing;
        }

        // 5. 创建家长账号
        ParentAccount account = new ParentAccount();
        account.setParentId(UUID.randomUUID());
        account.setTenantId(tenantId);
        account.setPhone(phone);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setDisplayName(buildDisplayName(relation));
        account.setStatus(ParentAccount.STATUS_ACTIVE);
        account.setCreatedAt(Instant.now());
        account.setUpdatedAt(Instant.now());
        try {
            parentAccountMapper.insert(account);
        } catch (DuplicateKeyException dup) {
            // TOC-UP-048：并发注册撞唯一约束 uq_parent_phone → 转业务错误（原落 500）
            throw new BizException(ErrorCode.PARAM_INVALID, "该手机号已注册，请直接登录或稍后重试");
        }

        // 6. 创建关联
        try {
            createLink(account.getParentId(), student.getUserId(), relation, tenantId);
        } catch (DuplicateKeyException dup) {
            // TOC-UP-048：并发重复绑定同一学生撞唯一约束 uq_parent_student → 转业务错误（原落 500）
            throw new BizException(ErrorCode.PARAM_INVALID, "该手机号已绑定此学生，请直接登录");
        }

        return account;
    }

    /**
     * 家长登录：手机号 + 密码
     */
    public ParentAccount login(String phone, String password) {
        // 前置认证链路（无 JWT，手机号跨租户找账号）：显式声明系统作用域（M1-003 fail-fast 配套）
        return TenantContextHolder.callAsSystem(() -> doLogin(phone, password));
    }

    private ParentAccount doLogin(String phone, String password) {
        // AC-89-01：家长端接入锁定向（doing/89 N-001，原零防护）
        lockoutService.checkLockout(phone);
        ParentAccount account = parentAccountMapper.selectOne(
                new LambdaQueryWrapper<ParentAccount>()
                        .eq(ParentAccount::getPhone, phone)
                        .eq(ParentAccount::getStatus, ParentAccount.STATUS_ACTIVE)
                        .last("LIMIT 1")
        );
        if (account == null || !passwordEncoder.matches(password, account.getPasswordHash())) {
            lockoutService.recordFailure(phone);
            throw new BizException(ErrorCode.UNAUTHORIZED, "手机号或密码错误");
        }
        lockoutService.clearFailures(phone);

        // S-001（doing/93）：家长登录补齐租户门禁（SEC-004，原路径缺失——与业务登录不对称）
        if (!tenantAccessGuard.isLoginAllowed(account.getTenantId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "学校账号暂时不可用，请联系管理员");
        }

        // 更新最后登录时间
        ParentAccount update = new ParentAccount();
        update.setParentId(account.getParentId());
        update.setLastLoginAt(Instant.now());
        parentAccountMapper.updateById(update);

        return account;
    }

    /**
     * 查询家长绑定的所有学生
     * BUG-P-P06-01：放宽至含 withdrawn（撤回同意冻结）——家长端须能看到冻结孩子
     * （同意管理页展示"已撤回"状态、周报返回业务拒绝），而非孩子凭空消失。
     */
    public List<User> getLinkedStudents(UUID parentId) {
        // 注册/登录响应内调用时无租户上下文（家长租户跨校不定）：系统作用域 + parentId 显式过滤
        return TenantContextHolder.callAsSystem(() -> {
            List<ParentStudentLink> links = parentStudentLinkMapper.selectList(
                    new LambdaQueryWrapper<ParentStudentLink>()
                            .eq(ParentStudentLink::getParentId, parentId)
            );
            return links.stream()
                    .map(link -> userMapper.selectById(link.getStudentUserId()))
                    .filter(u -> u != null)
                    .toList();
        });
    }

    private void createLink(UUID parentId, UUID studentUserId, String relation, UUID tenantId) {
        ParentStudentLink link = new ParentStudentLink();
        link.setLinkId(UUID.randomUUID());
        link.setTenantId(tenantId);
        link.setParentId(parentId);
        link.setStudentUserId(studentUserId);
        link.setRelation(relation != null ? relation : "parent");
        link.setCreatedAt(Instant.now());
        parentStudentLinkMapper.insert(link);
    }

    private String buildDisplayName(String relation) {
        return switch (relation != null ? relation : "") {
            case "father" -> "爸爸";
            case "mother" -> "妈妈";
            case "grandparent" -> "祖父母";
            default -> "家长";
        };
    }
}
