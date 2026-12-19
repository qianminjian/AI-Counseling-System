package com.mindsafe.service.toc;

import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.domain.entity.TocFamilyAccount;
import com.mindsafe.domain.entity.User;
import com.mindsafe.domain.mapper.TocFamilyAccountMapper;
import com.mindsafe.domain.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * toC 访问主体状态守卫（发布就绪加固，2026-12-20）。
 * <p>
 * 解决两类隐私删除/禁用后的凭证残留：
 * <ul>
 *   <li>隐私删除后家庭账号 DISABLED，但旧 refreshToken 仍可换新 accessToken；</li>
 *   <li>删除孩子档案/隐私删除后，影子用户已删除，但已签发的孩子 accessToken
 *       （2h TTL）在过期前仍被 {@code JwtAuthenticationFilter} 视为已认证。</li>
 * </ul>
 * 仅对 toC 身份生效（平台级家庭账号 / TOC 租户影子学生），toB 业务 token 零影响。
 * 数据库异常按未激活处理（fail-closed），避免已删除主体的请求继续落库。
 */
@Service
public class TocAccountGuard {

    private static final Logger log = LoggerFactory.getLogger(TocAccountGuard.class);

    /** toC 家长 token 的 userType（与 TocAuthProvider 签发值一致） */
    public static final String USER_TYPE_TOC_PARENT = "toc_parent";

    private final TocFamilyAccountMapper familyAccountMapper;
    private final UserMapper userMapper;

    public TocAccountGuard(TocFamilyAccountMapper familyAccountMapper, UserMapper userMapper) {
        this.familyAccountMapper = familyAccountMapper;
        this.userMapper = userMapper;
    }

    /** 家庭账号存在且 ACTIVE 才允许继续使用 toC 家长凭证/刷新。 */
    public boolean isActiveFamilyAccount(UUID familyAccountId) {
        if (familyAccountId == null) {
            return false;
        }
        try {
            TocFamilyAccount account = familyAccountMapper.selectById(familyAccountId);
            return account != null && TocFamilyAccount.STATUS_ACTIVE.equals(account.getStatus());
        } catch (Exception e) {
            log.warn("toC 家庭账号状态校验失败（按未激活处理）: familyAccountId={}, error={}",
                    familyAccountId, e.getMessage());
            return false;
        }
    }

    /** TOC 租户影子学生存在、ACTIVE 且仍为 student（隐私删除/档案删除后立即失效）。 */
    public boolean isActiveChildUser(UUID userId) {
        if (userId == null) {
            return false;
        }
        try {
            Boolean active = TenantContextHolder.callAsSystem(() -> {
                User user = userMapper.selectById(userId);
                return user != null
                        && TocTenant.TENANT_ID.equals(user.getTenantId())
                        && User.STATUS_ACTIVE.equalsIgnoreCase(user.getStatus())
                        && User.USER_TYPE_STUDENT.equalsIgnoreCase(user.getUserType());
            });
            return Boolean.TRUE.equals(active);
        } catch (Exception e) {
            log.warn("toC 孩子影子用户状态校验失败（按未激活处理）: userId={}, error={}",
                    userId, e.getMessage());
            return false;
        }
    }
}
