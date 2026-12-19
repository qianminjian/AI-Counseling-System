package com.mindsafe.service.toc;

import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.domain.entity.TocFamilyAccount;
import com.mindsafe.domain.entity.User;
import com.mindsafe.domain.mapper.TocFamilyAccountMapper;
import com.mindsafe.domain.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * TocAccountGuard 测试（发布就绪加固：禁用家庭账号/已删除影子用户凭证立即失效）。
 */
class TocAccountGuardTest {

    private TocFamilyAccountMapper familyAccountMapper;
    private UserMapper userMapper;
    private TocAccountGuard guard;

    private final UUID accountId = UUID.randomUUID();
    private final UUID childId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        familyAccountMapper = mock(TocFamilyAccountMapper.class);
        userMapper = mock(UserMapper.class);
        guard = new TocAccountGuard(familyAccountMapper, userMapper);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("家庭账号：ACTIVE 通过，DISABLED/不存在/null 拒绝，查询异常 fail-closed")
    void familyAccountStates() {
        TocFamilyAccount active = new TocFamilyAccount();
        active.setFamilyAccountId(accountId);
        active.setStatus(TocFamilyAccount.STATUS_ACTIVE);
        when(familyAccountMapper.selectById(accountId)).thenReturn(active);
        assertThat(guard.isActiveFamilyAccount(accountId)).isTrue();

        active.setStatus(TocFamilyAccount.STATUS_DISABLED);
        assertThat(guard.isActiveFamilyAccount(accountId)).isFalse();

        when(familyAccountMapper.selectById(accountId)).thenReturn(null);
        assertThat(guard.isActiveFamilyAccount(accountId)).isFalse();
        assertThat(guard.isActiveFamilyAccount(null)).isFalse();

        when(familyAccountMapper.selectById(accountId)).thenThrow(new RuntimeException("db down"));
        assertThat(guard.isActiveFamilyAccount(accountId)).isFalse();
    }

    private User childUser(String tenant, String status, String userType) {
        User u = new User();
        u.setUserId(childId);
        u.setTenantId(tenant == null ? null : UUID.fromString(tenant));
        u.setStatus(status);
        u.setUserType(userType);
        return u;
    }

    @Test
    @DisplayName("孩子影子用户：TOC 租户 + ACTIVE + student 通过；其余状态/租户/删除拒绝")
    void childUserStates() {
        when(userMapper.selectById(childId))
                .thenReturn(childUser(TocTenant.TENANT_ID.toString(), User.STATUS_ACTIVE, User.USER_TYPE_STUDENT));
        assertThat(guard.isActiveChildUser(childId)).isTrue();
        assertThat(TenantContextHolder.get()).isNull();
        assertThat(TenantContextHolder.isSystemScope()).isFalse();

        when(userMapper.selectById(childId))
                .thenReturn(childUser(TocTenant.TENANT_ID.toString(), User.STATUS_SUSPENDED, User.USER_TYPE_STUDENT));
        assertThat(guard.isActiveChildUser(childId)).isFalse();

        when(userMapper.selectById(childId))
                .thenReturn(childUser(UUID.randomUUID().toString(), User.STATUS_ACTIVE, User.USER_TYPE_STUDENT));
        assertThat(guard.isActiveChildUser(childId)).isFalse();

        when(userMapper.selectById(childId))
                .thenReturn(childUser(TocTenant.TENANT_ID.toString(), User.STATUS_ACTIVE, User.USER_TYPE_TEACHER));
        assertThat(guard.isActiveChildUser(childId)).isFalse();

        when(userMapper.selectById(childId)).thenReturn(null);
        assertThat(guard.isActiveChildUser(childId)).isFalse();
        assertThat(guard.isActiveChildUser(null)).isFalse();

        when(userMapper.selectById(childId)).thenThrow(new RuntimeException("db down"));
        assertThat(guard.isActiveChildUser(childId)).isFalse();
    }
}
