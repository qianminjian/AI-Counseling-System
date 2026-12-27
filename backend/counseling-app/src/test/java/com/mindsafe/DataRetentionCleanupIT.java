package com.mindsafe;

import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.service.consent.ConsentWithdrawalService;
import com.mindsafe.service.retention.DataRetentionCleanupJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 数据保留期清理与同意撤回真实 PostgreSQL 集成测试（COMP-AUDIT-001 P1-1 补齐）。
 * <p>
 * 合规核对报告（DOC-146）遗留：`DataRetentionCleanupJob` 仅有 Mockito 单测，
 * 真实数据库清理（180/365 规则、撤回学生优先清理）与 @Async 系统级审计落库（tenant_id=NULL）
 * 未在真实 PG 验证；本 IT 在真实 PostgreSQL + 真实事务/异步线程/TaskDecorator 租户传播下验证：
 * <ul>
 *   <li>普通 180 天 / 高风险 365 天消息摘要与会话到期删除、未到期/非 completed 保留；</li>
 *   <li>撤回学生声纹/长期记忆/情绪日记优先清理且不影响未撤回学生；</li>
 *   <li>主任务与撤回清理两条系统级审计（tenant_id=NULL、detail 归一化为合法 JSON）异步落库；</li>
 *   <li>同意撤回：冻结账号 + 删除画像 + 撤回留痕 + 删除旧 guardian_consent + 审计落库 + 幂等。</li>
 * </ul>
 * 由 {@link AbstractIntegrationTest} 的 CI_DB_URL 外置 PG/Redis 模式运行（CI service 或本地隔离 PG）。
 */
class DataRetentionCleanupIT extends AbstractIntegrationTest {

    private static final String SCHEMA = "tenant_template";

    @Autowired private DataSource dataSource;
    @Autowired private DataRetentionCleanupJob cleanupJob;
    @Autowired private ConsentWithdrawalService consentWithdrawalService;

    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
    }

    private UUID insertStudentUser(UUID tenantId, String status) {
        UUID userId = UUID.randomUUID();
        jdbc.update("INSERT INTO " + SCHEMA + ".users (user_id, tenant_id, user_type, status, created_at, updated_at) "
                + "VALUES (?, ?, 'student', ?, now(), now())", userId, tenantId, status);
        return userId;
    }

    private UUID insertSession(UUID tenantId, UUID studentUserId, String status, Integer riskSnapshot, Instant createdAt) {
        UUID sessionId = UUID.randomUUID();
        jdbc.update("INSERT INTO " + SCHEMA + ".counseling_sessions "
                        + "(session_id, tenant_id, student_user_id, session_status, risk_level_snapshot, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                sessionId, tenantId, studentUserId, status, riskSnapshot,
                Timestamp.from(createdAt), Timestamp.from(createdAt));
        return sessionId;
    }

    private UUID insertSummary(UUID tenantId, UUID sessionId, UUID studentUserId, Integer riskLevel, Instant createdAt) {
        UUID summaryId = UUID.randomUUID();
        jdbc.update("INSERT INTO " + SCHEMA + ".message_summaries "
                        + "(summary_id, tenant_id, session_id, student_user_id, risk_level, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                summaryId, tenantId, sessionId, studentUserId, riskLevel, Timestamp.from(createdAt));
        return summaryId;
    }

    private void insertVoiceprint(UUID studentUserId, UUID tenantId) {
        jdbc.update("INSERT INTO " + SCHEMA + ".voiceprint_embeddings (user_id, tenant_id, embedding) "
                + "VALUES (?, ?, ?::jsonb)", studentUserId, tenantId, "[0.1,0.2,0.3]");
    }

    private UUID insertLongTermMemory(UUID studentUserId, UUID tenantId) {
        UUID memoryId = UUID.randomUUID();
        jdbc.update("INSERT INTO " + SCHEMA + ".long_term_memories "
                        + "(memory_id, tenant_id, student_user_id, content) VALUES (?, ?, ?, ?)",
                memoryId, tenantId, studentUserId, "集成测试长期记忆");
        return memoryId;
    }

    private UUID insertEmotionDiary(UUID studentUserId, UUID tenantId) {
        UUID diaryId = UUID.randomUUID();
        jdbc.update("INSERT INTO " + SCHEMA + ".emotion_diaries "
                        + "(diary_id, tenant_id, student_user_id, emotion_label, diary_date) VALUES (?, ?, ?, ?, CURRENT_DATE)",
                diaryId, tenantId, studentUserId, "happy");
        return diaryId;
    }

    private int countById(String table, String idColumn, UUID id) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + "." + table + " WHERE " + idColumn + " = ?",
                Integer.class, id);
        return n == null ? 0 : n;
    }

    /** 等待 @Async 审计落库（TaskDecorator 传播租户/系统作用域）并返回匹配行。 */
    private List<Map<String, Object>> awaitAudit(String action, Instant since, int expected) {
        long deadline = System.currentTimeMillis() + 10_000;
        List<Map<String, Object>> rows = List.of();
        while (System.currentTimeMillis() < deadline) {
            rows = jdbc.queryForList("SELECT tenant_id, user_id, resource_id, detail FROM " + SCHEMA + ".audit_logs "
                    + "WHERE action = ? AND created_at >= ? ORDER BY created_at DESC", action, Timestamp.from(since));
            if (rows.size() >= expected) {
                return rows;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return rows;
    }

    /** 等待指定资源（如撤回学生用户 ID）的 @Async 审计落库，避免与其他用例的同类审计混淆。 */
    private List<Map<String, Object>> awaitAuditByResource(String action, UUID resourceId, Instant since) {
        long deadline = System.currentTimeMillis() + 10_000;
        List<Map<String, Object>> rows = List.of();
        while (System.currentTimeMillis() < deadline) {
            rows = jdbc.queryForList("SELECT tenant_id, user_id, resource_id, detail FROM " + SCHEMA + ".audit_logs "
                            + "WHERE action = ? AND resource_id = ? AND created_at >= ? ORDER BY created_at DESC",
                    action, resourceId, Timestamp.from(since));
            if (!rows.isEmpty()) {
                return rows;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return rows;
    }

    @Test
    @DisplayName("真实PG：180/365 保留期清理仅删除到期普通/高风险摘要与会话，系统级审计异步落库")
    void cleanupRetentionPolicyAndSystemAuditInRealPostgres() {
        UUID tenantId = UUID.randomUUID();
        UUID studentId = insertStudentUser(tenantId, "active");
        Instant now = Instant.now();
        Instant d10 = now.minus(10, ChronoUnit.DAYS);
        Instant d200 = now.minus(200, ChronoUnit.DAYS);
        Instant d400 = now.minus(400, ChronoUnit.DAYS);

        // 会话：普通到期(删) / 普通 risk=NULL 到期(删) / 普通未到期(留) / 高风险 200 天(留，365 规则) / 高风险 400 天(删) / 非 completed 到期(留)
        UUID sNormalOld = insertSession(tenantId, studentId, "completed", 0, d200);
        UUID sNormalNullRiskOld = insertSession(tenantId, studentId, "completed", null, d200);
        UUID sNormalRecent = insertSession(tenantId, studentId, "completed", 1, d10);
        UUID sHighRisk200 = insertSession(tenantId, studentId, "completed", 2, d200);
        UUID sHighRisk400 = insertSession(tenantId, studentId, "completed", 3, d400);
        UUID sActiveOld = insertSession(tenantId, studentId, "active", 0, d200);

        // 消息摘要：普通到期(删) / 普通 risk=NULL 到期(删) / 普通未到期(留) / 高风险 200 天(留) / 高风险 400 天(删)
        UUID mNormalOld = insertSummary(tenantId, sNormalOld, studentId, 0, d200);
        UUID mNormalNullOld = insertSummary(tenantId, sNormalNullRiskOld, studentId, null, d200);
        UUID mNormalRecent = insertSummary(tenantId, sNormalRecent, studentId, 1, d10);
        UUID mHighRisk200 = insertSummary(tenantId, sHighRisk200, studentId, 2, d200);
        UUID mHighRisk400 = insertSummary(tenantId, sHighRisk400, studentId, 3, d400);

        // 前置：待删除行确实已入库（避免插入失败导致“断言删除成功”空转）
        assertThat(countById("message_summaries", "summary_id", mNormalOld)).isEqualTo(1);
        assertThat(countById("message_summaries", "summary_id", mNormalNullOld)).isEqualTo(1);
        assertThat(countById("message_summaries", "summary_id", mHighRisk400)).isEqualTo(1);
        assertThat(countById("counseling_sessions", "session_id", sNormalOld)).isEqualTo(1);
        assertThat(countById("counseling_sessions", "session_id", sNormalNullRiskOld)).isEqualTo(1);
        assertThat(countById("counseling_sessions", "session_id", sHighRisk400)).isEqualTo(1);

        Instant since = Instant.now().minusSeconds(1);

        cleanupJob.executeCleanup();

        // 到期删除
        assertThat(countById("message_summaries", "summary_id", mNormalOld)).isZero();
        assertThat(countById("message_summaries", "summary_id", mNormalNullOld)).isZero();
        assertThat(countById("message_summaries", "summary_id", mHighRisk400)).isZero();
        assertThat(countById("counseling_sessions", "session_id", sNormalOld)).isZero();
        assertThat(countById("counseling_sessions", "session_id", sNormalNullRiskOld)).isZero();
        assertThat(countById("counseling_sessions", "session_id", sHighRisk400)).isZero();
        // 保留
        assertThat(countById("message_summaries", "summary_id", mNormalRecent)).isEqualTo(1);
        assertThat(countById("message_summaries", "summary_id", mHighRisk200)).isEqualTo(1);
        assertThat(countById("counseling_sessions", "session_id", sNormalRecent)).isEqualTo(1);
        assertThat(countById("counseling_sessions", "session_id", sHighRisk200)).isEqualTo(1);
        assertThat(countById("counseling_sessions", "session_id", sActiveOld)).isEqualTo(1);

        // 系统级审计异步落库（tenant_id=NULL，detail 为归一化合法 JSON）
        List<Map<String, Object>> successAudits = awaitAudit("DATA_RETENTION_CLEANUP", since, 1);
        assertThat(successAudits).isNotEmpty();
        assertThat(successAudits.get(0).get("tenant_id")).isNull();
        assertThat(String.valueOf(successAudits.get(0).get("detail"))).contains("定期清理");
        Integer errorAudits = jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".audit_logs "
                + "WHERE action = 'DATA_RETENTION_CLEANUP_ERROR' AND created_at >= ?", Integer.class, Timestamp.from(since));
        assertThat(errorAudits).isZero();
    }

    @Test
    @DisplayName("真实PG：同意撤回冻结账号/删画像/留痕/删旧同意并幂等；撤回学生声纹记忆日记优先清理且审计落库")
    void consentWithdrawalAndWithdrawnStudentCleanupInRealPostgres() {
        UUID tenantId = UUID.randomUUID();
        UUID withdrawnStudent = insertStudentUser(tenantId, "active");
        UUID activeStudent = insertStudentUser(tenantId, "active");

        // 撤回前：画像 + guardian_consent + 撤回学生/未撤回学生各自的三类数据
        UUID profileId = UUID.randomUUID();
        jdbc.update("INSERT INTO " + SCHEMA + ".student_profiles (profile_id, tenant_id, user_id) VALUES (?, ?, ?)",
                profileId, tenantId, withdrawnStudent);
        UUID guardianConsentId = UUID.randomUUID();
        jdbc.update("INSERT INTO " + SCHEMA + ".consent_records "
                        + "(consent_id, user_id, tenant_id, consent_type, consent_version, consented_at) "
                        + "VALUES (?, ?, ?, 'guardian_consent', 'v0.1', now())",
                guardianConsentId, withdrawnStudent, tenantId);
        insertVoiceprint(withdrawnStudent, tenantId);
        UUID memoryId = insertLongTermMemory(withdrawnStudent, tenantId);
        UUID diaryId = insertEmotionDiary(withdrawnStudent, tenantId);
        insertVoiceprint(activeStudent, tenantId);
        UUID activeMemoryId = insertLongTermMemory(activeStudent, tenantId);
        UUID activeDiaryId = insertEmotionDiary(activeStudent, tenantId);

        Instant since = Instant.now().minusSeconds(1);
        TenantContextHolder.set(tenantId);
        try {
            consentWithdrawalService.withdrawConsent(tenantId, withdrawnStudent);
            // 幂等：重复撤回不重复写留痕
            consentWithdrawalService.withdrawConsent(tenantId, withdrawnStudent);
        } finally {
            TenantContextHolder.clear();
        }

        assertThat(jdbc.queryForObject("SELECT status FROM " + SCHEMA + ".users WHERE user_id = ?",
                String.class, withdrawnStudent)).isEqualTo("withdrawn");
        assertThat(countById("student_profiles", "profile_id", profileId)).isZero();
        assertThat(countById("consent_records", "consent_id", guardianConsentId)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".consent_records "
                        + "WHERE user_id = ? AND tenant_id = ? AND consent_type = 'consent_withdrawal'",
                Integer.class, withdrawnStudent, tenantId)).isEqualTo(1);
        // 撤回审计（租户作用域，@Async 继承 TaskDecorator 传播的租户上下文）
        List<Map<String, Object>> withdrawAudits = awaitAuditByResource("CONSENT_WITHDRAW", withdrawnStudent, since);
        assertThat(withdrawAudits).isNotEmpty();
        assertThat(withdrawAudits.get(0).get("tenant_id")).isNotNull();

        // 撤回不立即删声纹/记忆/日记，由每日清理任务的撤回学生优先清理完成（R-009 口径）
        Integer beforeCleanup = jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".voiceprint_embeddings WHERE user_id = ?",
                Integer.class, withdrawnStudent);
        assertThat(beforeCleanup).isEqualTo(1);

        Instant cleanupSince = Instant.now().minusSeconds(1);
        cleanupJob.executeCleanup();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".voiceprint_embeddings WHERE user_id = ?",
                Integer.class, withdrawnStudent)).isZero();
        assertThat(countById("long_term_memories", "memory_id", memoryId)).isZero();
        assertThat(countById("emotion_diaries", "diary_id", diaryId)).isZero();
        // 未撤回学生数据不受影响
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".voiceprint_embeddings WHERE user_id = ?",
                Integer.class, activeStudent)).isEqualTo(1);
        assertThat(countById("long_term_memories", "memory_id", activeMemoryId)).isEqualTo(1);
        assertThat(countById("emotion_diaries", "diary_id", activeDiaryId)).isEqualTo(1);

        List<Map<String, Object>> cleanupAudits = awaitAudit("DATA_RETENTION_WITHDRAWAL_CLEANUP", cleanupSince, 1);
        assertThat(cleanupAudits).isNotEmpty();
        assertThat(cleanupAudits.get(0).get("tenant_id")).isNull();
        assertThat(String.valueOf(cleanupAudits.get(0).get("detail"))).contains("撤回学生优先清理");
    }
}
