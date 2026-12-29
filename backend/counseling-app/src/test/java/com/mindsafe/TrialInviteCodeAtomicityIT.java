package com.mindsafe;

import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.domain.entity.User;
import com.mindsafe.service.auth.TrialAuthService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * TOC-052：试用邀请码并发消费原子性集成测试（真实 PostgreSQL + Spring 事务代理）。
 * <p>
 * 旧实现「selectOne 校验 → 创建用户/同意 → updateById(usedCount = 读值 + 1)」两步非原子：
 * 并发注册同一邀请码可同时通过校验（单次码被多人使用；共享码超用且计数丢失更新）。
 * 本 IT 仅通过公开服务入口 {@link TrialAuthService#registerTrialUser} 并发调用，不依赖内部实现。
 * 由 {@link AbstractIntegrationTest} 的 CI_DB_URL 外置 PG/Redis 模式运行。
 */
class TrialInviteCodeAtomicityIT extends AbstractIntegrationTest {

    private static final String SCHEMA = "tenant_template";

    @Autowired private DataSource dataSource;
    @Autowired private TrialAuthService trialAuthService;

    private JdbcTemplate jdbc;
    private final List<UUID> createdCodeIds = new ArrayList<>();
    private String nicknamePrefix;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        nicknamePrefix = "IT" + UUID.randomUUID().toString().replace("-", "").substring(0, 4);
    }

    @AfterEach
    void cleanup() {
        List<UUID> userIds = jdbc.queryForList(
                "SELECT user_id FROM " + SCHEMA + ".users WHERE tenant_id = ? AND pseudonym LIKE ?",
                UUID.class, TrialAuthService.TRIAL_TENANT_ID, nicknamePrefix + "%");
        for (UUID userId : userIds) {
            jdbc.update("DELETE FROM " + SCHEMA + ".consent_records WHERE user_id = ?", userId);
            jdbc.update("DELETE FROM " + SCHEMA + ".users WHERE user_id = ?", userId);
        }
        for (UUID codeId : createdCodeIds) {
            jdbc.update("DELETE FROM " + SCHEMA + ".trial_invite_codes WHERE code_id = ?", codeId);
        }
        createdCodeIds.clear();
    }

    private String insertInviteCode(int maxUses) {
        UUID codeId = UUID.randomUUID();
        String code = "IT" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        jdbc.update("INSERT INTO " + SCHEMA + ".trial_invite_codes "
                        + "(code_id, tenant_id, code, max_uses, used_count, expires_at, status, created_at) "
                        + "VALUES (?, ?, ?, ?, 0, ?, 'active', now())",
                codeId, TrialAuthService.TRIAL_TENANT_ID, code, maxUses,
                Timestamp.from(Instant.now().plusSeconds(3600)));
        createdCodeIds.add(codeId);
        return code;
    }

    private List<Object> raceRegister(String code, int threads, int round) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                final int idx = i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(10, TimeUnit.SECONDS);
                    String nickname = nicknamePrefix + "r" + round + "t" + idx;
                    try {
                        return trialAuthService.registerTrialUser(code, nickname, 15, null, "boy", "v0.1", null);
                    } catch (Exception e) {
                        return e;
                    }
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> f : futures) {
                results.add(f.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("TOC-052 单次邀请码 8 线程并发注册仅 1 个成功，绑定该用户且计数=1（3 轮）")
    void singleUseInviteCodeConcurrentRegistrationOnlyOneSucceeds() throws Exception {
        for (int round = 0; round < 3; round++) {
            String code = insertInviteCode(1);
            List<Object> results = raceRegister(code, 8, round);

            List<User> users = results.stream()
                    .filter(User.class::isInstance).map(User.class::cast).toList();
            List<BizException> failures = results.stream()
                    .filter(BizException.class::isInstance).map(BizException.class::cast).toList();

            assertThat(users).as("round %d 成功注册用户数", round).hasSize(1);
            assertThat(failures).as("round %d 被拒绝数", round).hasSize(7);
            assertThat(failures).allSatisfy(e -> assertThat(e.getCode())
                    .isIn(ErrorCode.INVITE_CODE_INVALID.code(), ErrorCode.INVITE_CODE_EXHAUSTED.code()));

            UUID codeId = jdbc.queryForObject(
                    "SELECT code_id FROM " + SCHEMA + ".trial_invite_codes WHERE tenant_id = ? AND code = ?",
                    UUID.class, TrialAuthService.TRIAL_TENANT_ID, code);
            assertThat(jdbc.queryForObject(
                    "SELECT used_count FROM " + SCHEMA + ".trial_invite_codes WHERE code_id = ?",
                    Integer.class, codeId)).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT bound_user_id FROM " + SCHEMA + ".trial_invite_codes WHERE code_id = ?",
                    UUID.class, codeId)).isEqualTo(users.get(0).getUserId());

            // 顺序重放同一已用尽邀请码仍被拒绝
            final String replayNickname = nicknamePrefix + "rp" + round;
            BizException replay = assertThrows(BizException.class,
                    () -> trialAuthService.registerTrialUser(code, replayNickname,
                            15, null, "boy", "v0.1", null));
            assertThat(replay.getCode())
                    .isIn(ErrorCode.INVITE_CODE_INVALID.code(), ErrorCode.INVITE_CODE_EXHAUSTED.code());
        }
    }

    @Test
    @DisplayName("TOC-052 共享邀请码 max_uses=3 12 线程并发注册恰好 3 个成功且计数=3（无丢失更新）")
    void sharedInviteCodeConcurrentRegistrationRespectsMaxUses() throws Exception {
        String code = insertInviteCode(3);
        List<Object> results = raceRegister(code, 12, 9);

        long success = results.stream().filter(User.class::isInstance).count();
        List<BizException> failures = results.stream()
                .filter(BizException.class::isInstance).map(BizException.class::cast).toList();

        assertThat(success).isEqualTo(3);
        assertThat(failures).hasSize(9);
        assertThat(failures).allSatisfy(e -> assertThat(e.getCode())
                .isIn(ErrorCode.INVITE_CODE_INVALID.code(), ErrorCode.INVITE_CODE_EXHAUSTED.code()));

        UUID codeId = jdbc.queryForObject(
                "SELECT code_id FROM " + SCHEMA + ".trial_invite_codes WHERE tenant_id = ? AND code = ?",
                UUID.class, TrialAuthService.TRIAL_TENANT_ID, code);
        assertThat(jdbc.queryForObject(
                "SELECT used_count FROM " + SCHEMA + ".trial_invite_codes WHERE code_id = ?",
                Integer.class, codeId)).isEqualTo(3);
        assertThat(jdbc.queryForObject(
                "SELECT bound_user_id FROM " + SCHEMA + ".trial_invite_codes WHERE code_id = ?",
                UUID.class, codeId)).isNull();
    }
}
