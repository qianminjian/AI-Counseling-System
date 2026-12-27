package com.mindsafe;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.domain.entity.TocChildProfile;
import com.mindsafe.domain.entity.TocFamilyAccount;
import com.mindsafe.domain.mapper.StudentProfileMapper;
import com.mindsafe.domain.mapper.TocChildProfileMapper;
import com.mindsafe.domain.mapper.TocFamilyAccountMapper;
import com.mindsafe.service.device.DevicePreferenceService;
import com.mindsafe.service.device.DeviceService;
import com.mindsafe.service.security.FieldEncryptionService;
import com.mindsafe.service.toc.TocChildProfileCreateDTO;
import com.mindsafe.service.toc.TocDeviceService;
import com.mindsafe.service.toc.TocFamilyService;
import com.mindsafe.service.toc.TocObservationService;
import com.mindsafe.service.toc.TocPrivacyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * toC 持久化与事务集成测试（真实 PostgreSQL + Spring 事务代理）。
 * <p>
 * 覆盖近期 ToC 后端加固的真实数据库路径：
 * <ul>
 *   <li>TOC-UP-027：恢复出厂显式 SET server_url = NULL + 解绑；</li>
 *   <li>TOC-UP-032：unbind 对 BizException 不回滚外层事务（避免 rollback-only / UnexpectedRollbackException）；</li>
 *   <li>TOC-UP-034：updateProfileFields 清空可选字段与并发删除 0 行返回；</li>
 *   <li>TOC-UP-021：设备偏好显式清空可选字段；</li>
 *   <li>TOC-UP-007：隐私删除全量数据跨表事务提交。</li>
 * </ul>
 * 由 {@link AbstractIntegrationTest} 的 CI_DB_URL 外置 PG/Redis 模式运行（CI service 或本地隔离 PG）；
 * 不依赖 Testcontainers 启动 Docker。
 */
class TocPostgresIntegrationIT extends AbstractIntegrationTest {

    @Autowired private DataSource dataSource;
    @Autowired private DeviceService deviceService;
    @Autowired private TocDeviceService tocDeviceService;
    @Autowired private TocFamilyService tocFamilyService;
    @Autowired private TocPrivacyService tocPrivacyService;
    @Autowired private DevicePreferenceService devicePreferenceService;
    @Autowired private TocChildProfileMapper profileMapper;
    @Autowired private TocObservationService tocObservationService;
    @Autowired private StudentProfileMapper studentProfileMapper;
    @Autowired private TocFamilyAccountMapper tocFamilyAccountMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
    }

    private String uniqueCode(String prefix) {
        return (prefix + UUID.randomUUID().toString().replace("-", "")).substring(0, 11).toUpperCase();
    }

    private String syntheticPhone(String prefix) {
        return prefix + String.format("%08d", Math.floorMod(UUID.randomUUID().getLeastSignificantBits(), 100_000_000L));
    }

    @Test
    @DisplayName("TOC-UP-027 factoryReset 在真实 PG 清空 server_url 并解绑")
    void factoryReset_clearsServerUrlAndUnbindsInRealPostgres() {
        UUID deviceId = UUID.randomUUID();
        String deviceCode = uniqueCode("FR");
        String sn = "SN-" + UUID.randomUUID().toString().substring(0, 8);
        jdbc.update("INSERT INTO tenant_template.device (device_id, device_code, sn, device_type, status, server_url, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'desk_toy', 'ONLINE_BOUND', 'https://old.example', now(), now())",
                deviceId, deviceCode, sn);
        UUID bindingId = UUID.randomUUID();
        jdbc.update("INSERT INTO tenant_template.device_bindings (binding_id, device_id, bind_type, bind_target_id, bound_by, status, bound_at) "
                        + "VALUES (?, ?, 'CLASS', ?, 'pg-it', 'ACTIVE', now())",
                bindingId, deviceId, UUID.randomUUID());

        Map<String, Object> result = deviceService.factoryReset(deviceCode, "pg-it");

        assertThat(result.get("status")).isEqualTo("UNACTIVATED");
        assertThat(result.get("unboundCount")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.device WHERE device_id = ? AND status = 'UNACTIVATED' AND server_url IS NULL",
                Integer.class, deviceId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM tenant_template.device_bindings WHERE binding_id = ?", String.class, bindingId))
                .isEqualTo("UNBOUND");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.device_operations WHERE device_code = ? AND action = 'factory-reset'",
                Integer.class, deviceCode)).isEqualTo(1);
    }

    @Test
    @DisplayName("TOC-UP-034/TOC-UP-015 档案更新清空可选字段；删除后显式更新返回 0 行")
    void updateProfile_clearsNullableFieldsAndZeroRowsInRealPostgres() {
        UUID accountId = UUID.randomUUID();
        TocChildProfile created = tocFamilyService.createProfile(accountId,
                new TocChildProfileCreateDTO("PG小明", 8, "MALE", "恐龙,画画"));
        UUID profileId = created.getProfileId();

        Map<String, Object> body = new HashMap<>();
        body.put("nickname", "PG小明明");
        body.put("age", null);
        body.put("gender", "");
        body.put("interests", "");
        TocChildProfile updated = tocFamilyService.updateProfile(accountId, profileId, body);

        assertThat(updated.getNickname()).isEqualTo("PG小明明");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.toc_child_profiles WHERE profile_id = ? AND nickname = 'PG小明明' "
                        + "AND age IS NULL AND gender IS NULL AND interests IS NULL",
                Integer.class, profileId)).isEqualTo(1);

        jdbc.update("DELETE FROM tenant_template.toc_child_profiles WHERE profile_id = ?", profileId);
        int rows = profileMapper.updateProfileFields(profileId, accountId, "已删除", null, null, null, Instant.now());
        assertThat(rows).isZero();
    }

    @Test
    @DisplayName("TOC-UP-032 unbind 业务异常不将外层真实事务标记 rollback-only")
    void unbindBizExceptionDoesNotMarkOuterTransactionRollbackOnlyInRealPostgres() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        UUID accountId = UUID.randomUUID();
        String markerPhone = syntheticPhone("900");

        tx.executeWithoutResult(status -> {
            try {
                tocDeviceService.unbind(accountId, "MISSING0001", "pg-it");
                throw new AssertionError("应抛出 BizException");
            } catch (BizException e) {
                assertThat(e.getMessage()).contains("设备不存在");
            }
            try {
                deviceService.unbind("MISSING0001", "pg-it");
                throw new AssertionError("应抛出 BizException");
            } catch (BizException e) {
                assertThat(e.getMessage()).contains("设备不存在");
            }
            jdbc.update("INSERT INTO tenant_template.toc_family_accounts (family_account_id, phone, status, created_at, updated_at) "
                    + "VALUES (?, ?, 'ACTIVE', now(), now())", accountId, markerPhone);
        });

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.toc_family_accounts WHERE family_account_id = ? AND status = 'ACTIVE'",
                Integer.class, accountId)).isEqualTo(1);
    }

    @Test
    @DisplayName("TOC-UP-007 隐私全量删除跨真实 PG 表提交（设备/偏好/档案/影子身份/账号禁用）")
    void privacyDeleteAllData_commitsAcrossRealPostgresTables() {
        UUID accountId = UUID.randomUUID();
        jdbc.update("INSERT INTO tenant_template.toc_family_accounts (family_account_id, phone, status, created_at, updated_at) "
                + "VALUES (?, ?, 'ACTIVE', now(), now())", accountId, syntheticPhone("901"));
        TocChildProfile profile = tocFamilyService.createProfile(accountId,
                new TocChildProfileCreateDTO("PG隐私孩", 9, "FEMALE", "画画"));
        UUID deviceId = UUID.randomUUID();
        String deviceCode = uniqueCode("PD");
        jdbc.update("INSERT INTO tenant_template.device (device_id, device_code, sn, device_type, status, server_url, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'desk_toy', 'ONLINE_BOUND', 'https://old.example', now(), now())",
                deviceId, deviceCode, "SN-" + UUID.randomUUID().toString().substring(0, 8));
        jdbc.update("INSERT INTO tenant_template.device_bindings (binding_id, device_id, bind_type, bind_target_id, student_id, bound_by, status, bound_at) "
                        + "VALUES (?, ?, 'FAMILY', ?, ?, 'pg-it', 'ACTIVE', now())",
                UUID.randomUUID(), deviceId, accountId, profile.getProfileId());
        devicePreferenceService.setPreferences(accountId, deviceCode, 60, "bobo", "gentle");

        Map<String, Object> result = tocPrivacyService.deleteAllData(accountId);

        assertThat(result.get("accountStatus")).isEqualTo("DISABLED");
        assertThat(result.get("deletedProfiles")).isEqualTo(1);
        assertThat(result.get("unboundDevices")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM tenant_template.toc_family_accounts WHERE family_account_id = ?", String.class, accountId))
                .isEqualTo("DISABLED");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.toc_child_profiles WHERE family_account_id = ?", Integer.class, accountId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.users WHERE user_id = ?", Integer.class, profile.getProfileId()))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.consent_records WHERE user_id = ?", Integer.class, profile.getProfileId()))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.device_preferences WHERE family_account_id = ?", Integer.class, accountId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT status FROM tenant_template.device WHERE device_id = ?", String.class, deviceId))
                .isEqualTo("ONLINE_UNBOUND");
        assertThat(jdbc.queryForObject(
                "SELECT status FROM tenant_template.device_bindings WHERE device_id = ?", String.class, deviceId))
                .isEqualTo("UNBOUND");
    }

    @Test
    @DisplayName("TOC-UP-021 设备偏好显式清空可选字段在真实 PG 持久化 NULL")
    void devicePreferences_explicitNullClearsFieldsInRealPostgres() {
        UUID accountId = UUID.randomUUID();
        String deviceCode = uniqueCode("PF");
        devicePreferenceService.setPreferences(accountId, deviceCode, 60, "bobo", "gentle");
        devicePreferenceService.setPreferences(accountId, deviceCode, null, null, null);

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.device_preferences WHERE family_account_id = ? AND device_code = ? "
                        + "AND volume IS NULL AND voice_persona IS NULL AND dialogue_pref IS NULL",
                Integer.class, accountId, deviceCode)).isEqualTo(1);
    }

    @Test
    @DisplayName("TOC-UP-040 观察合并乐观版本更新在真实 PG 生效且陈旧版本更新 0 行")
    void observationMergeUsesOptimisticVersionInRealPostgres() {
        UUID profileId = UUID.randomUUID();
        jdbc.update("INSERT INTO tenant_template.student_profiles (profile_id, tenant_id, user_id, growth_track, "
                        + "personality_traits, resilience, social_graph, version, last_updated_at, created_at) "
                        + "VALUES (?, ?, ?, '{}', '{}', '{}', '{}', 1, now(), now())",
                profileId, TocTenant.TENANT_ID, profileId);
        String raw = "{\"session_summary\":{\"main_topic\":\"story\",\"emotion_tone\":\"happy\","
                + "\"summary\":\"今天听了故事\"},\"observation\":{\"emotion\":{\"dominant\":\"happy\","
                + "\"positive_count\":2,\"negative_count\":0},\"interests\":[\"恐龙\"]}}";

        String summary = tocObservationService.applyObservation(TocTenant.TENANT_ID, profileId, raw);

        assertThat(summary).contains("story");
        assertThat(jdbc.queryForObject(
                "SELECT version FROM tenant_template.student_profiles WHERE profile_id = ?",
                Integer.class, profileId)).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.student_profiles WHERE profile_id = ? "
                        + "AND growth_track::text LIKE '%恐龙%'",
                Integer.class, profileId)).isEqualTo(1);

        // 陈旧 expectedVersion=1 的并发更新在真实 PG 受影响 0 行（触发重读重试而不是覆盖）
        int stale = TenantContextHolder.callAsSystem(() -> studentProfileMapper.updateTocObservationFields(
                profileId, TocTenant.TENANT_ID, "{}", "{}", "{}", "{}", 2, 1, Instant.now()));
        assertThat(stale).isZero();
    }

    @Test
    @DisplayName("TOC-UP-044 启用字段加密后 toC 手机号确定性密文可等值查询/解密且密文唯一约束生效")
    void deterministicPhoneCipherSupportsLookupAndUniqueConstraintInRealPostgres() {
        byte[] keyBytes = new byte[32];
        for (int i = 0; i < 32; i++) keyBytes[i] = (byte) i;
        FieldEncryptionService encryption = new FieldEncryptionService(
                true, Base64.getEncoder().encodeToString(keyBytes), 1, "", new StandardEnvironment());
        String phone = syntheticPhone("138");
        String storedPhone = encryption.encryptDeterministic(phone);
        UUID accountId = UUID.randomUUID();
        jdbc.update("INSERT INTO tenant_template.toc_family_accounts "
                        + "(family_account_id, phone, status, created_at, updated_at) VALUES (?, ?, 'ACTIVE', now(), now())",
                accountId, storedPhone);

        TocFamilyAccount found = TenantContextHolder.callAsSystem(() -> tocFamilyAccountMapper.selectOne(
                new LambdaQueryWrapper<TocFamilyAccount>()
                        .eq(TocFamilyAccount::getPhone, encryption.encryptDeterministic(phone))));

        assertThat(found).isNotNull();
        assertThat(found.getFamilyAccountId()).isEqualTo(accountId);
        assertThat(found.getPhone()).isEqualTo(storedPhone);
        assertThat(encryption.decrypt(found.getPhone())).isEqualTo(phone);

        // 确定性密文等值 → 唯一约束 uk_toc_family_phone 对重复手机号生效（原随机 IV 密文不相等导致可重复注册）
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO tenant_template.toc_family_accounts "
                        + "(family_account_id, phone, status, created_at, updated_at) VALUES (?, ?, 'ACTIVE', now(), now())",
                UUID.randomUUID(), encryption.encryptDeterministic(phone)))
                .isInstanceOf(DuplicateKeyException.class);

        jdbc.update("DELETE FROM tenant_template.toc_family_accounts WHERE family_account_id = ?", accountId);
    }
}
