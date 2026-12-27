# 数据保留期清理与同意撤回真实 PostgreSQL 集成验证（2026-12-27，DOC-187 / COMP-INT-001）

> 任务来源：负责人「继续推进商用准备可本地完成项」。对应 `reports/commercial-readiness-2026-12-26.md` P1-1（在隔离/CI PostgreSQL 环境执行 `DataRetentionCleanupJob` 真实清理演练与审计落库验证）与 `reports/compliance-retention-and-ai-label-audit-2026-12-26.md` §1.2-1 的验证缺口。
> 范围：仅新增集成测试 `backend/counseling-app/src/test/java/com/mindsafe/DataRetentionCleanupIT.java`（`*IT`，CI `mvn verify`/failsafe 自动执行，surefire 单测不计入）；**无生产代码/配置/schema/API 变更**；未改动删除口径/留存策略（非撤回留存口径、≤15 工作日人工响应仍属待负责人/法务确认项，红线 #7）；未访问生产/真实数据；测试提交后经负责人批准推送 `origin/main` 并在 CI 复核（见 §六）；未部署/发布。

## 一、背景（验证缺口）

- `DataRetentionCleanupJob`（180/365 天消息摘要与会话清理、撤回学生声纹/长期记忆/情绪日记优先清理、系统级审计）此前只有 Mockito 单测（`DataRetentionCleanupJobTest` 4 例）与 `ConsentWithdrawalServiceTest`，**真实 SQL/DDL/事务/@Async 审计落库/租户作用域传播**未在真实数据库验证（DOC-146 §1.2-1 明确登记）。
- `AuditLogService.log` 为 `@Async`，经 `TenantContextPropagationConfig` TaskDecorator 传播租户/系统作用域；`V47` 放开 `audit_logs.tenant_id` 可空；这些只在单测断言“调用了 log(...)”，未验证真实异步线程写入成功。

## 二、新增集成测试与验证内容

`DataRetentionCleanupIT extends AbstractIntegrationTest`（真实 PostgreSQL + Spring Boot 上下文 + 真实事务/异步线程），2 个用例：

1. `cleanupRetentionPolicyAndSystemAuditInRealPostgres`：
   - 构造普通到期（200 天）/ 普通 risk=NULL 到期 / 普通未到期（10 天）/ 高风险 200 天（未到期，365 规则）/ 高风险 400 天（到期）/ 非 completed 到期会话，以及对应的消息摘要；
   - 前置断言待删行已入库；执行 `cleanupJob.executeCleanup()`；
   - 断言到期普通/高风险摘要与会话精确删除，未到期/高风险 200 天/非 completed 会话保留；
   - 轮询断言系统级审计异步落库：`DATA_RETENTION_CLEANUP` 行存在、`tenant_id IS NULL`、`detail` 为归一化合法 JSON（含「定期清理」），且无 `DATA_RETENTION_CLEANUP_ERROR`。
2. `consentWithdrawalAndWithdrawnStudentCleanupInRealPostgres`：
   - 构造 active 学生 + 画像 + `guardian_consent` 记录；撤回学生与另一未撤回学生各写入声纹/长期记忆/情绪日记；
   - `TenantContextHolder.set(tenantId)`（模拟请求线程）调用 `ConsentWithdrawalService.withdrawConsent` 两次（第二次验证幂等）；
   - 断言：`users.status=withdrawn`、画像已删、旧 `guardian_consent` 已删、`consent_withdrawal` 留痕恰 1 条；`CONSENT_WITHDRAW` 审计按 resourceId 异步落库（带租户）；
   - 清理前撤回学生声纹仍在（撤回不立即删，由每日任务优先清理）；执行 `executeCleanup()` 后断言撤回学生声纹/长期记忆/情绪日记全删、未撤回学生数据全部保留；`DATA_RETENTION_WITHDRAWAL_CLEANUP` 系统级审计（`tenant_id IS NULL`）落库。

## 三、隔离边界与真实执行证据

- 隔离目录：`mktemp -d /private/tmp/mindsafe-retention-GoxeFE`（`realpath` 一致、非符号链接）；复制 `backend/`（排除 `target/`、`.git/`、`.env*`、`__pycache__`）与 `data/` 语料到副本；`~/.m2/repository` 以 APFS clone 复制到副本 `home/.m2`；`HOME`/`TMPDIR` 重定向到副本；`mvn -o` 离线；原树 `backend/*/target` 未触碰。
- 隔离 PostgreSQL 15.17：`initdb` 于副本内、随机端口 `65104`、socket/日志在副本内；创建 `uuid-ossp` + `pgcrypto` 扩展；按版本序执行 **48/50 迁移**（跳过需 pgvector 的 `V24__knowledge_base_rag.sql` 与 `V30__knowledge_review_fields.sql`），37 张 tenant_template 表；Spring 以 `CI_DB_URL` 外置模式 + `SPRING_FLYWAY_ENABLED=false` 运行（Redis 仅占位环境变量，本测试不依赖 Redis）。
- 执行结果：
  - `DataRetentionCleanupIT` 首次运行 **2 tests / 0 failures / 0 errors / 0 skipped，BUILD SUCCESS**；
  - 优化断言后复跑 **2/2 passed（2.766 s）**；
  - **负向对照（红）**：仅在隔离副本通过环境变量 `MINDSAFE_SECURITY_DATA_RETENTION_NORMAL_SESSION_DAYS=99999`、`...HIGH_RISK...=99999` 运行 → `cleanupRetentionPolicyAndSystemAuditInRealPostgres` 失败（`expected: 0 but was: 1`），撤销环境变量恢复默认后复跑通过（证明用例可真实检出清理策略失效，非空转）；
  - 与既有 `TocPostgresIntegrationIT` 同库同批运行：**9 tests / 0 failures / 0 errors / 0 skipped**；
  - 隔离库查询确认审计已真实落库：`CONSENT_WITHDRAW` 4 条（tenant_null=false），`DATA_RETENTION_CLEANUP` 8 条（tenant_null=true）、`DATA_RETENTION_WITHDRAWAL_CLEANUP` 7 条（tenant_null=true），`detail` 形如 `{"message": "定期清理: 删除消息摘要 N 条, 删除会话 N 条 (普通保留180天/高风险保留365天)"}`。
- 后端全量单测（隔离副本，含 `data/` 语料）：**2661 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 530 / service 1398 / api 603 / app 12）。注：未复制 `data/` 语料时 `KnowledgeCorpusParserTest` 2 例按 `assumeTrue` 跳过（非本轮引入，复制语料后 6/6 通过）。
- 隔离资源清理：停止副本内 PostgreSQL（`pg_ctl stop`），删除 `/private/tmp/mindsafe-retention-GoxeFE` 并确认 **ABSENT**；无远程资源、无 Redis 容器/隧道。
- **边界自检（如实记录）**：本轮开始时一条命令误在 `/private/tmp/.mindsafe_retention_tmp_path` 写入固定路径指针文件；随即只读核查 `stat` 显示 birth=modify=2026-12-27 18:48:08、39 字节常规文件、内容为本轮隔离目录路径，确认由本轮新建后删除并确认 ABSENT；未覆盖/删除任何预存文件，后续未再写目录外固定路径。

## 四、限制

- 测试 profile `application-test.yml` 将 `data-retention.cleanup-cron` 设为 `-`（禁用调度），本 IT 直接调用 `executeCleanup()` 验证清理与审计逻辑，**未验证 cron 定时触发本身**（`@EnableScheduling` 与 cron 配置已在 DOC-146 静态核对；生产调度时间另由运行日志/监控确认）。
- 本地 PG 缺 pgvector 扩展，跳过 V24/V30（本 IT 涉及表均在其余 48 个迁移内）；CI `backend-build-test` 使用 `pgvector/pgvector:pg16` + 完整 50 迁移已执行本 IT 通过（2026-12-27 CI run 52099913240，见 §六）。
- 本 IT 未改变非撤回学生 `emotion_diaries`/声纹/长期记忆留存口径、未完成超期会话策略、多实例调度去重，也未覆盖 ≤15 工作日人工响应 SOP（均待负责人/法务确认或运营落地，沿用 DOC-146 结论）。

## 五、变更文件

| 文件 | 变更 |
|---|---|
| `backend/counseling-app/src/test/java/com/mindsafe/DataRetentionCleanupIT.java` | 新增真实 PostgreSQL 集成测试（2 例）：保留期 180/365 清理规则 + 系统级异步审计落库；同意撤回 + 撤回学生优先清理 + 审计落库 + 幂等 |
| `reports/data-retention-cleanup-pg-it-2026-12-27.md` | 本报告 |
| `CHANGELOG.md` | 新增本轮变更记录 |
| `design/BEACON.md`、`design/TASK-TRACKER.md`、`design/05_系统测试指导.md`、`design/07_商业化实施合规专题方案.md` | 同步 COMP-INT-001 / DOC-187 记录（不改变合规/发布门禁结论） |
| `reports/commercial-readiness-2026-12-26.md`、`reports/compliance-retention-and-ai-label-audit-2026-12-26.md`、`reports/toc-commercial-release-push-2026-12-26.md` | 更新 P1-1/P1 验证缺口状态与索引 |

## 六、CI 复核结果（2026-12-27，推送后）

- 负责人批准推送后，本地提交 `567b9b53` 推送至 `origin/main`（`5bf0fcc9..567b9b53`）。
- GitHub Actions CI run **52099913240**（headSha `567b9b53`）**success**：
  - `Backend Build & Test` success：CI PostgreSQL 16.16 + pgvector，Flyway `Successfully applied 50 migrations`；**`DataRetentionCleanupIT` Tests run: 2, Failures: 0, Errors: 0, Skipped: 0**；`TocPostgresIntegrationIT` 7/7、`TocRedisIntegrationIT` 4/4；failsafe IT 合计 **43 tests，0 failures/0 errors/0 skipped**；`BUILD SUCCESS`；覆盖率门禁 Overall line 91% / Core service line 90%。
  - `Frontend Build Check (student-h5 / parent-h5 / teacher-web / admin-web)`、`JDK 25 Compile Smoke`、`Dependency Vulnerability Scan`、`Shell Tools Test (scripts)`、`Detect Service Changes` 全部 success；`Python Services Test (tts/voice)`、`Docker Build Smoke (tts/voice)` skipped（未改 tts/voice 服务）；`WeCom Notify on Failure` skipped。
- 该 CI 结果补齐了本地隔离 PG（跳过 pgvector 的 V24/V30）与 CI 完整 50 迁移/PG16 环境之间的差异验证。
