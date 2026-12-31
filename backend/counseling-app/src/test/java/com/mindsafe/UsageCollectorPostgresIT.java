package com.mindsafe;

import com.mindsafe.service.common.CounselingTimeZone;
import com.mindsafe.service.usage.UsageCollector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 计量采集器真实 PostgreSQL 集成测试（TOC-055）。
 * <p>
 * 生产实况：UsageCollector 两个定时任务把 {@code java.time.Instant} 直接传给
 * {@code JdbcTemplate.update}，pgjdbc 无法推断 SQL 类型
 * （PSQLException: Can't infer the SQL type to use for an instance of java.time.Instant），
 * 每 30 分钟抛 BadSqlGrammarException、usage_events 从未写入。原单测 mock JdbcTemplate
 * （any() 匹配）无法发现绑定类型错误。本 IT 在真实 PostgreSQL 验证：
 * <ul>
 *   <li>collectLlmCalls：按租户聚合 30min 窗口内 status='success' 的 total_tokens，
 *       窗口外/失败调用不计；重复执行幂等（UNIQUE + ON CONFLICT DO NOTHING）；</li>
 *   <li>collectActiveStudents：按租户统计上海时区当日去重学生数，窗口外会话不计；重复执行幂等。</li>
 * </ul>
 */
class UsageCollectorPostgresIT extends AbstractIntegrationTest {

    private static final String SCHEMA = "tenant_template";

    @Autowired private DataSource dataSource;
    @Autowired private UsageCollector usageCollector;

    private JdbcTemplate jdbc;
    private final Set<UUID> tenantIds = new HashSet<>();
    private final List<UUID> sessionIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void cleanUp() {
        for (UUID tenantId : tenantIds) {
            jdbc.update("DELETE FROM " + SCHEMA + ".usage_events WHERE tenant_id = ?", tenantId);
            jdbc.update("DELETE FROM " + SCHEMA + ".model_call_logs WHERE tenant_id = ?", tenantId);
        }
        for (UUID sessionId : sessionIds) {
            jdbc.update("DELETE FROM " + SCHEMA + ".counseling_sessions WHERE session_id = ?", sessionId);
        }
        for (UUID userId : userIds) {
            jdbc.update("DELETE FROM " + SCHEMA + ".users WHERE user_id = ?", userId);
        }
        tenantIds.clear();
        sessionIds.clear();
        userIds.clear();
    }

    private UUID newTenantId() {
        UUID tenantId = UUID.randomUUID();
        tenantIds.add(tenantId);
        return tenantId;
    }

    private void insertCallLog(UUID tenantId, int totalTokens, String status, Instant createdAt) {
        jdbc.update("INSERT INTO " + SCHEMA + ".model_call_logs "
                        + "(call_log_id, tenant_id, agent_name, total_tokens, status, created_at) "
                        + "VALUES (?, ?, 'it-agent', ?, ?, ?)",
                UUID.randomUUID(), tenantId, totalTokens, status, Timestamp.from(createdAt));
    }

    private UUID insertStudent(UUID tenantId) {
        UUID userId = UUID.randomUUID();
        jdbc.update("INSERT INTO " + SCHEMA + ".users (user_id, tenant_id, user_type, status, created_at, updated_at) "
                + "VALUES (?, ?, 'student', 'active', now(), now())", userId, tenantId);
        userIds.add(userId);
        return userId;
    }

    private UUID insertSession(UUID tenantId, UUID studentUserId, Instant startedAt) {
        UUID sessionId = UUID.randomUUID();
        jdbc.update("INSERT INTO " + SCHEMA + ".counseling_sessions "
                        + "(session_id, tenant_id, student_user_id, started_at, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                sessionId, tenantId, studentUserId,
                Timestamp.from(startedAt), Timestamp.from(startedAt), Timestamp.from(startedAt));
        sessionIds.add(sessionId);
        return sessionId;
    }

    @Test
    @DisplayName("真实PG：collectLlmCalls 按租户聚合窗口内成功调用 token，失败/窗口外不计，重复执行幂等")
    void collectLlmCallsAggregatesAndIsIdempotentInRealPostgres() {
        UUID tenantA = newTenantId();
        UUID tenantB = newTenantId();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        Instant windowStart = now.minus(30, ChronoUnit.MINUTES);

        // 租户 A：窗口内成功 12+18=30；窗口内失败 999 不计；窗口外成功 500 不计
        insertCallLog(tenantA, 12, "success", now.minus(10, ChronoUnit.MINUTES));
        insertCallLog(tenantA, 18, "success", now.minus(1, ChronoUnit.MINUTES));
        insertCallLog(tenantA, 999, "error", now.minus(5, ChronoUnit.MINUTES));
        insertCallLog(tenantA, 500, "success", windowStart.minus(1, ChronoUnit.MINUTES));
        // 租户 B：窗口内成功 7
        insertCallLog(tenantB, 7, "success", now.minus(3, ChronoUnit.MINUTES));

        usageCollector.collectLlmCalls();

        List<Map<String, Object>> eventsA = jdbc.queryForList(
                "SELECT value, unit, event_time FROM " + SCHEMA + ".usage_events "
                        + "WHERE tenant_id = ? AND metric = 'llm_call'", tenantA);
        assertThat(eventsA).hasSize(1);
        assertThat(((Number) eventsA.get(0).get("value")).intValue()).isEqualTo(30);
        assertThat(eventsA.get(0).get("unit")).isEqualTo("token");
        assertThat(((Timestamp) eventsA.get(0).get("event_time")).toInstant())
                .isIn(windowStart, windowStart.plus(1, ChronoUnit.MINUTES));

        List<Map<String, Object>> eventsB = jdbc.queryForList(
                "SELECT value, unit FROM " + SCHEMA + ".usage_events "
                        + "WHERE tenant_id = ? AND metric = 'llm_call'", tenantB);
        assertThat(eventsB).hasSize(1);
        assertThat(((Number) eventsB.get(0).get("value")).intValue()).isEqualTo(7);
        assertThat(eventsB.get(0).get("unit")).isEqualTo("token");

        // 幂等：同窗口重复执行不新增、不覆盖
        usageCollector.collectLlmCalls();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".usage_events "
                + "WHERE tenant_id = ? AND metric = 'llm_call'", Integer.class, tenantA)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT value::int FROM " + SCHEMA + ".usage_events "
                + "WHERE tenant_id = ? AND metric = 'llm_call'", Integer.class, tenantA)).isEqualTo(30);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".usage_events "
                + "WHERE tenant_id = ? AND metric = 'llm_call'", Integer.class, tenantB)).isEqualTo(1);
    }

    @Test
    @DisplayName("真实PG：collectActiveStudents 按租户统计上海时区当日去重学生数，窗口外会话不计，重复执行幂等")
    void collectActiveStudentsCountsDistinctStudentsAndIsIdempotentInRealPostgres() {
        UUID tenantA = newTenantId();
        UUID tenantB = newTenantId();
        Instant dayStartBefore = CounselingTimeZone.todayStart();
        Instant now = Instant.now();

        UUID stuA1 = insertStudent(tenantA);
        UUID stuA2 = insertStudent(tenantA);
        UUID stuB = insertStudent(tenantB);

        // 租户 A：stuA1 两次会话 + stuA2 一次 → 去重 2；昨日的会话不计
        insertSession(tenantA, stuA1, now);
        insertSession(tenantA, stuA1, now);
        insertSession(tenantA, stuA2, now);
        insertSession(tenantA, stuA1, dayStartBefore.minus(1, ChronoUnit.HOURS));
        // 租户 B：1 个学生
        insertSession(tenantB, stuB, now);

        usageCollector.collectActiveStudents();

        Instant dayStartAfter = CounselingTimeZone.todayStart();
        List<Map<String, Object>> eventsA = jdbc.queryForList(
                "SELECT value, unit, event_time FROM " + SCHEMA + ".usage_events "
                        + "WHERE tenant_id = ? AND metric = 'active_student_snapshot'", tenantA);
        assertThat(eventsA).hasSize(1);
        assertThat(((Number) eventsA.get(0).get("value")).intValue()).isEqualTo(2);
        assertThat(eventsA.get(0).get("unit")).isEqualTo("count");
        assertThat(((Timestamp) eventsA.get(0).get("event_time")).toInstant())
                .isIn(dayStartBefore, dayStartAfter);

        List<Map<String, Object>> eventsB = jdbc.queryForList(
                "SELECT value FROM " + SCHEMA + ".usage_events "
                        + "WHERE tenant_id = ? AND metric = 'active_student_snapshot'", tenantB);
        assertThat(eventsB).hasSize(1);
        assertThat(((Number) eventsB.get(0).get("value")).intValue()).isEqualTo(1);

        // 幂等：同一天重复执行不新增、不覆盖
        usageCollector.collectActiveStudents();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".usage_events "
                + "WHERE tenant_id = ? AND metric = 'active_student_snapshot'", Integer.class, tenantA)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT value::int FROM " + SCHEMA + ".usage_events "
                + "WHERE tenant_id = ? AND metric = 'active_student_snapshot'", Integer.class, tenantA)).isEqualTo(2);
    }
}
