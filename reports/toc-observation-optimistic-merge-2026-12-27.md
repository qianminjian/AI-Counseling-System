# toC 会话观察合并乐观版本更新修复（2026-12-27，DOC-179 / TOC-UP-040）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；审查 AUX_TOC_001 会话观察落库并发路径，按隔离边界先红后绿修复。
> 范围：`StudentProfileMapper`、`TocObservationService` 及其单测/集成测试；无 schema/API 路径/`.env` 变更；未推送、未部署、未发布（生产仍运行上一已验证版本）。

## 一、缺陷与证据（修复前）

- 代码事实：`TocObservationService.applyObservation` 先读取 `student_profiles`，在内存中合并 `growth_track.toc_observations`、`personality_traits.dominant_interests`、`resilience.self_efficacy/coping_skills_used`、`social_graph.help_seeking`，再通过 MyBatis-Plus `updateById` 写回（`version` 仅置为读取值+1，但不参与 WHERE 条件）。
- 并发场景：同一孩子两个会话几乎同时结束（例如设备重连/多端）时，两个异步观察提炼都读到同一版本画像，各自合并后先后 `updateById`；后写者覆盖前写者的 JSONB 与 version（lost update），导致一条观察丢失、画像证据计数回退。`StudentProfile.version` 虽存在但未做乐观锁校验。
- 既有 `TocObservationServiceTest` 仅覆盖串行合并，未覆盖版本冲突。

## 二、修复内容

- `StudentProfileMapper` 新增 `updateTocObservationFields(...)`：
  `UPDATE tenant_template.student_profiles SET growth_track=CAST(#{growthTrack} AS jsonb), personality_traits=CAST(... AS jsonb), resilience=CAST(... AS jsonb), social_graph=CAST(... AS jsonb), version=#{version}, last_updated_at=#{updatedAt} WHERE profile_id=#{profileId} AND tenant_id=#{tenantId} AND version=#{expectedVersion}`。
- `TocObservationService`：
  - 移除以 `updateById` 写回；改为按当前读取版本执行乐观条件更新；
  - 受影响 0 行时重新读取最新画像重新合并，最多重试 `MAX_MERGE_ATTEMPTS=3` 次；重试期间若画像被删除则按既有隐私竞态策略跳过返回 null，不重建数据；
  - 重试耗尽记录 WARN 并放弃本次写入（不覆盖他人已提交结果），仍返回 null 不影响对话主流程；
  - 保留既有白名单清洗、PII 脱敏、最多 20 条观察、缺失画像不复活等行为。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-obs-44YLjW`）

- 隔离边界：mktemp 新建、realpath 一致非符号链接、0 符号链接；`mvn -o` 离线（克隆 `~/.m2` 到副本内）；本地隔离 PostgreSQL 15.17（数据/socket/日志均在副本内，随机端口；按序执行 48/50 迁移，跳过需 pgvector 的 V24/V30；`SPRING_FLYWAY_ENABLED=false` + `CI_DB_URL` 外置模式）。
- 红测（修复前）：`TocObservationServiceTest` **7 tests / 5 failures**（既有 3 个断言新方法 + 新增并发重试/重试耗尽用例失败）。
- 绿测（修复后）：`TocObservationServiceTest` **7 passed**；新增用例：
  - 版本冲突：第一次更新 0 行 → 重读 version=4 的画像 → 再次更新 expected=4/version=5 成功，最终两条观察均存在；
  - 恒冲突：3 次重试后返回 null 且不调用 `updateById`。
- 真实 PostgreSQL 集成：`TocPostgresIntegrationIT` 新增 `observationMergeUsesOptimisticVersionInRealPostgres`（真实 PG 插入 version=1 画像 → `applyObservation` 后 version=2、growth_track 含观察；陈旧 expectedVersion=1 的直接更新返回 0 行）。最终 **6 tests / 0 failures / BUILD SUCCESS**。
- 回归：隔离副本后端全量单测 **2650 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 530 / service 1387 / api 603 / app 12）。
- 清理：隔离 PostgreSQL 已停止（pg_isready 确认），副本已删除确认 **ABSENT**；原树产物未触碰。

## 四、限制

- 未做真实多线程并发压测；并发安全性由「乐观版本 WHERE + 单测确定性重试 + 真实 PG 陈旧版本 0 行」组合验证；高并发下最多重试 3 次后放弃本次观察（WARN 日志），属于既有「不影响对话/摘要主流程」的 fail-safe 取舍。
- 无数据库 schema 变更；旧行 version 为 NOT NULL（默认 1），若存在历史 NULL 按 0 处理会在重试/失败路径保守放弃。

## 五、变更文件

| 文件 | 变更 |
|---|---|
| `backend/counseling-domain/src/main/java/com/mindsafe/domain/mapper/StudentProfileMapper.java` | 新增 `updateTocObservationFields` 乐观版本更新（JSONB CAST） |
| `backend/counseling-service/src/main/java/com/mindsafe/service/toc/TocObservationService.java` | 观察合并改乐观版本更新 + 最多 3 次重读重试 |
| `backend/counseling-service/src/test/java/com/mindsafe/service/toc/TocObservationServiceTest.java` | 更新断言并新增并发冲突重试/耗尽 2 用例 |
| `backend/counseling-app/src/test/java/com/mindsafe/TocPostgresIntegrationIT.java` | 新增真实 PG 乐观版本合并用例（总数 6） |
| `reports/toc-observation-optimistic-merge-2026-12-27.md` | 本报告 |
