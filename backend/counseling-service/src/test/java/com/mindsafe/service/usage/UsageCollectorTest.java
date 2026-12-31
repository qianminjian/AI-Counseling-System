package com.mindsafe.service.usage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 计量采集器单元测试（ADMIN-P3-01，M4 采集层：llm_call 聚合 + 活跃学生快照）
 * <p>
 * TOC-055：JDBC 绑定参数必须是 JDBC 4.2 的 {@link OffsetDateTime}——pgjdbc 对
 * {@code java.time.Instant} 无法推断 SQL 类型（Can't infer the SQL type to use for an
 * instance of java.time.Instant），生产定时任务每次触发均抛 BadSqlGrammarException。
 */
class UsageCollectorTest {

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final UsageCollector collector = new UsageCollector(jdbcTemplate);

    @Test
    @DisplayName("collectLlmCalls：30min 窗口聚合写入，时间参数为 UTC OffsetDateTime（TOC-055）")
    void collectLlmCalls() {
        when(jdbcTemplate.update(anyString(), any(), any(), any())).thenReturn(3);

        collector.collectLlmCalls();

        ArgumentCaptor<Object> args = ArgumentCaptor.forClass(Object.class);
        verify(jdbcTemplate).update(anyString(), args.capture(), args.capture(), args.capture());
        List<Object> values = args.getAllValues();
        assertThat(values).hasSize(3).allSatisfy(v -> assertThat(v).isInstanceOf(OffsetDateTime.class));
        OffsetDateTime start = (OffsetDateTime) values.get(0);
        assertThat(values.get(1)).isEqualTo(start);
        assertThat(start.getOffset()).isEqualTo(ZoneOffset.UTC);
        assertThat(Duration.between(start, (OffsetDateTime) values.get(2))).isEqualTo(Duration.ofMinutes(30));
    }

    @Test
    @DisplayName("collectActiveStudents：当日活跃学生快照（Asia/Shanghai 日界），时间参数为 UTC OffsetDateTime（TOC-055）")
    void collectActiveStudents() {
        when(jdbcTemplate.update(anyString(), any(), any(), any())).thenReturn(2);

        collector.collectActiveStudents();

        ArgumentCaptor<Object> args = ArgumentCaptor.forClass(Object.class);
        verify(jdbcTemplate).update(anyString(), args.capture(), args.capture(), args.capture());
        List<Object> values = args.getAllValues();
        assertThat(values).hasSize(3).allSatisfy(v -> assertThat(v).isInstanceOf(OffsetDateTime.class));
        OffsetDateTime start = (OffsetDateTime) values.get(0);
        assertThat(values.get(1)).isEqualTo(start);
        assertThat(start.getOffset()).isEqualTo(ZoneOffset.UTC);
        assertThat(Duration.between(start, (OffsetDateTime) values.get(2))).isEqualTo(Duration.ofDays(1));
    }
}
