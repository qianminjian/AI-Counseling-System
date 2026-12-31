# 计量采集定时任务时间参数绑定修复（2026-12-29，TOC-055 / DOC-203）

> 任务来源：负责人「批准推送 93c8a039、92e8e6f7 并部署到生产」部署后日志巡检发现（见 `reports/production-deploy-device-state-2026-12-29.md` DOC-202 / OPS-REL-009）。
> 范围：修复既有生产缺陷 `UsageCollector` 两个定时任务的 JDBC 时间参数类型绑定并补真实 PostgreSQL 集成测试；无数据库 schema/Flyway 迁移、无 API 响应形状变更、无生产配置/密钥变更；未推送、未部署；本记录不含任何密钥或真实个人信息。

## 一、缺陷与证据

### 1.1 生产错误日志（2026-12-29T09:30:00Z）

- 部署 TOC-054 后巡检 `mindsafe-backend` 最近 10 分钟日志：`2026-12-29T09:30:00.050Z` `Unexpected error occurred in scheduled task`，堆栈指向 `UsageCollector.java:45`，异常 `BadSqlGrammarException` / `PSQLException: Can't infer the SQL type to use for an instance of java.time.Instant`。
- 经核对 `UsageCollector.java` 最近提交为 `da0f44bb`（2026-08-11，doing/89 时区统一 N-004），原始实现为 `44a6032f`（2026-08-09，ADMIN-P3-01）；TOC-054 部署 diff 未涉及该文件——**属既有生产缺陷**。

### 1.2 根因：`JdbcTemplate.update` 直接绑定 `java.time.Instant`

- `UsageCollector.collectLlmCalls()`（每 30 分钟 cron `0 */30 * * * *`）计算 `Instant windowStart` 后，把 3 个 `java.time.Instant`（`windowStart, windowStart, windowStart + 30min`）直接传入 `jdbcTemplate.update(sql, args...)`。
- `UsageCollector.collectActiveStudents()`（每日 00:30 cron `0 30 0 * * ?`）同样直接绑定 3 个 `java.time.Instant`（`dayStart, dayStart, dayStart + 1day`），首次触发（次日 00:30）也会同样失败。
- pgjdbc 在未指定 SQL Types 时无法为 `java.time.Instant` 推断 SQL 类型（JDBC 4.2 标准映射为 `OffsetDateTime` / `Timestamp` / `LocalDateTime` 等，不含 `Instant`），预处理语句绑定时即抛 `PSQLException`。
- 影响：`llm_call` 每 30 分钟聚合失败（每 30 分钟一条 ERROR）；`active_student_snapshot` 无法写入；`usage_events` 表无采集数据，平台用量报表（`/api/v1/ops/usage/summary`）恒为 0。
- 漏测原因：`UsageCollectorTest` 使用 Mockito mock `JdbcTemplate`（`any()` 匹配），未在真实 PostgreSQL 上执行绑定；`UsageCollector` 没有集成测试。既有其他 `JdbcTemplate` 时间参数调用（如 `OpsInsightsService`）使用 `Timestamp.from(...)`，未受影响。

### 1.3 红测证据（隔离 PostgreSQL 15 + Spring，对旧实现实跑）

- 单测 `UsageCollectorTest`（修改后断言参数为 `OffsetDateTime`）：**2 failures / 0 errors**——`isInstanceOf(OffsetDateTime.class)` 断言失败，实际参数为 `java.time.Instant`。
- 新增 `UsageCollectorPostgresIT`（真实 PG）：**2 errors / 0 failures**——两例均抛出 `org.springframework.jdbc.BadSqlGrammarException`，`Caused by: org.postgresql.util.PSQLException: Can't infer the SQL type to use for an instance of java.time.Instant. Use setObject() with an explicit Types value to specify the type to use.`（与生产错误一致）。

## 二、修复内容

- `UsageCollector.collectLlmCalls()`：时间参数改为 JDBC 4.2 的 `OffsetDateTime`（UTC 偏移）：`windowStart.atOffset(ZoneOffset.UTC)` 与 `windowStart.plus(LLM_WINDOW_MINUTES, ChronoUnit.MINUTES).atOffset(ZoneOffset.UTC)`，SQL 与聚合窗口语义不变。
- `UsageCollector.collectActiveStudents()`：同理改为 `dayStart.atOffset(ZoneOffset.UTC)` 与 `dayStart.plus(1, ChronoUnit.DAYS).atOffset(ZoneOffset.UTC)`，上海时区日界计算不变。
- 清理该文件未使用的 `java.time.ZoneId` import（`da0f44bb` 统一时区后遗留），补 `OffsetDateTime`/`ZoneOffset` import 与 TOC-055 注释。
- 测试：
  - `UsageCollectorTest`：用 `ArgumentCaptor` 捕获 3 个 JDBC 参数，断言均为 `OffsetDateTime`、偏移为 UTC、前两个参数相等、窗口时长分别为 30 分钟 / 1 天。
  - 新增 `backend/counseling-app/src/test/java/com/mindsafe/UsageCollectorPostgresIT.java`（2 例，真实 PostgreSQL）：
    - `collectLlmCalls`：按租户聚合 30min 窗口内 `status='success'` 的 `total_tokens`（12+18=30；失败调用 999 不计；窗口外 500 不计；另一租户 7 单独聚合）；`unit='token'`；重复执行幂等（行数/值不变）。
    - `collectActiveStudents`：按租户统计上海时区当日去重学生数（同一学生 2 次会话 + 另一学生 1 次 = 2；昨日会话不计），另一租户=1；`unit='count'`；重复执行幂等。
  - `backend/counseling-app/src/test/resources/application-test.yml`：在既有 IT 定时任务禁用段（`sla-escalation.scan-cron`、`data-retention.cleanup-cron`）下补 `usage-collector.llm-cron: "-"`、`snapshot-cron: "-"`，避免后台调度干扰 IT 隔离（与既有禁用约定一致）。

## 三、验证结果

- 红：`UsageCollectorTest` 2 failures（实际参数为 `java.time.Instant`）；`UsageCollectorPostgresIT` 2 errors（`BadSqlGrammarException` ← `PSQLException: Can't infer the SQL type to use for an instance of java.time.Instant`）。
- 定向绿：`UsageCollectorTest` **2/2**；`UsageCollectorPostgresIT` **2/2**。
- 后端全量单测（隔离副本离线 `mvn -o test`）：**2686 tests，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 531 / service 1421 / api 604 / app 12；`UsageCollectorTest` 仍为 2 tests，仅强化断言，未新增单测方法）。
- 真实 PostgreSQL 集成（隔离 PG 15.17，48/50 迁移跳过依赖 pgvector 的 V24/V30；无 Redis）：
  - `UsageCollectorPostgresIT` **2/2**（红 2 errors → 绿）；
  - 同批回归：`DeviceStateAtomicityIT` 5/5、`DeviceBindAtomicityIT` 2/2、`TrialInviteCodeAtomicityIT` 2/2、`TocPostgresIntegrationIT` 7/7、`ParentAuthFlowIT` 1/1、`DataRetentionCleanupIT` 2/2 → 合计 **21/21 passed，BUILD SUCCESS**。
- 隔离与清理：本轮隔离目录 `/private/tmp/mindsafe-usage-collector-dyknnv`（rsync 拷贝 `backend/`+`data/`，符号链接 0 个；`cp -cR` 克隆 `~/.m2/repository`；`HOME`/`TMPDIR`/`-Dmaven.repo.local`/`-Djava.io.tmpdir`/`-Duser.home` 全重定向）；隔离 PG 15 端口 62521 已停止（端口释放）、隔离目录已删除 ABSENT、无 `/private/tmp/mindsafe-*` 遗留；未连接/触碰生产或真实数据；原树 `backend/counseling-service/target`、`backend/counseling-app/target` mtime 仍为 2026-12-20 22:35:50 未变。

## 四、限制与后续

- 本地隔离 PG 跳过 V24/V30（本机无 pgvector）；推送后 CI 将在 PostgreSQL 16.16 + pgvector 完整 50 迁移下复跑全部 failsafe IT（新增 `UsageCollectorPostgresIT` 2 例将纳入，预计 failsafe 合计 64→66）。
- 本次仅本地提交，**未推送、未部署**；生产修复需负责人另行批准推送部署。
- 历史窗口不回溯：修复上线后定时任务只聚合此后到达的 30 分钟窗口；故障期间已产生的 `model_call_logs` 不会自动补写 `usage_events`（如需一次性按 30 分钟桶回填历史窗口，需另行批准并单独验证）。
- **计量口径差异（需负责人决策，本轮未改）**：`design/07_商业化实施合规专题方案.md` 与 `design/his/83_后台管理端AdminConsole设计方案.md` §5.4 载明活跃学生为「近 30 天有会话去重数，日快照」；现实现 `collectActiveStudents` 按上海时区**当日** `[dayStart, dayStart+24h)` 去重计数，且每日 00:30 触发时当日仅经过 00:00–00:30（其余时间无会话），同日 `event_time=dayStart` 因 `ON CONFLICT DO NOTHING` 不会再次刷新；另 `OpsInsightsService.usageSummary` 对 `active_student_snapshot` 做近 N 天 `SUM(value)`（对瞬时快照求和不具可加性）。本次仅修复阻断性的 JDBC 参数绑定，未擅自更改指标口径/调度时点/报表聚合方式；建议负责人确认口径后单独处理（A. 对齐设计：每日 00:30 生成截至当日 00:00 的近 30 天有会话去重学生数快照，报表改取最新快照而非 SUM；B. 保持「当日活跃」语义：改为 00:30 统计前一日 `[昨日 00:00, 今日 00:00)`、`event_time=昨日 00:00`，保留 SUM 语义）。

## 五、变更文件

- `backend/counseling-service/src/main/java/com/mindsafe/service/usage/UsageCollector.java`
- `backend/counseling-service/src/test/java/com/mindsafe/service/usage/UsageCollectorTest.java`
- `backend/counseling-app/src/test/java/com/mindsafe/UsageCollectorPostgresIT.java`（新增）
- `backend/counseling-app/src/test/resources/application-test.yml`
- 文档同步：本报告 + `CHANGELOG.md`、`design/BEACON.md`、`design/TASK-TRACKER.md`、`design/05_系统测试指导.md`、`reports/commercial-readiness-2026-12-26.md`、`reports/toc-commercial-release-push-2026-12-26.md`（DOC-203）
