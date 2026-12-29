# 设备绑定验证码失败计数回滚与并发绑定竞态修复（2026-12-29，TOC-053 / DOC-199）

> 任务来源：负责人「继续推进商用准备中可在本地完成的事项」（2026-12-29）。
> 范围：加固设备绑定 `DeviceService.bind`（toB 学校/班级/咨询室绑定与 toC 家庭绑定共用链路）；无数据库 schema/Flyway 迁移、无 API 响应形状变更、无配置/密钥变更；未推送、未部署；本记录不含任何密钥或真实个人信息。

## 一、缺陷与证据

### 1.1 验证码失败计数与锁定被事务回滚（防护失效）

- `DeviceService.bind` 标注 `@Transactional`（默认对 RuntimeException 回滚）。验证码错误分支先 `bindCodeMapper.updateById` 累加 `fail_count`（第 3 次同时写 `locked_until`），随即抛出 `BizException`（`RuntimeException`）→ Spring 回滚整个事务，失败计数与锁定从未真正提交到数据库。
- 影响：设计承诺的「3 次失败锁定 5 分钟」形同虚设——每次错误请求的计数都在抛异常时被回滚，6 位绑定验证码（5 分钟有效）可在有效期内被无限次猜测；依赖 `locked_until > now` 的锁定分支因 `locked_until` 永远不会落库而不可达。
- **红测证据**（隔离 PostgreSQL 15 + Spring 事务代理，`DeviceBindAtomicityIT.wrongCodeFailureCountPersistsAndLocks` 对旧实现实跑失败）：第 1 次错误验证码后 `fail_count` 期望 1 实际 0（`expected: 1 but was: 0`）；3 次错误后 `locked_until` 为空。

### 1.2 并发绑定绕过绑定态检查（同一设备产生多条 ACTIVE 绑定）

- `bind` 先用无锁 `requireDevice` 读取设备并 `isBound` 检查，再以 `latestActiveCode`（`ORDER BY created_at DESC LIMIT 1 FOR UPDATE`）锁定最新一条未使用验证码。`FOR UPDATE` 仅锁最新行：当设备存在两个未使用验证码 A(旧)/B(新) 时，T1 持 B 绑定提交后，T2（此前已通过 isBound 检查）在等锁结束后，PostgreSQL 在 READ COMMITTED 下跳过已作废的 B 行并回落命中 A 行，再次通过校验 → 同一设备写入第二条 ACTIVE 绑定（可分别绑定两个家庭/班级），设备绑定归属出现重复。
- **红测证据**（`DeviceBindAtomicityIT.concurrentBindWithTwoActiveCodesCreatesOnlyOneBinding` 对旧实现实跑失败）：第 0 轮两线程分别持 A/B 并发绑定同一设备，成功绑定数期望 1 实际 2（`expected: 1L but was: 2L`）。

## 二、修复内容

- `DeviceService.bind`：
  - `@Transactional(noRollbackFor = BizException.class)`：验证码错误分支的 `fail_count`/`locked_until` 更新随事务提交；其余 BizException（设备不存在/已绑定/无有效会话/已锁定/已过期）均在写操作前抛出，无部分写入被误提交问题。
  - 新增 `requireDeviceForUpdate`：`SELECT ... FOR UPDATE` 按 `device_code` 锁定设备行，`bind` 在锁内重读最新已提交设备状态后再 `isBound` 校验；同一设备的并发绑定被串行化，后到事务等锁结束后读到 `ONLINE_BOUND`（或最新 ACTIVE 绑定）即被拒绝。
  - `unbind` 与 `factoryReset` 同样改用 `requireDeviceForUpdate`，与 `bind` 统一以设备行锁串行化绑定态变更，避免 bind/unbind、bind/factoryReset 交错产生「ACTIVE 绑定 + 未绑定设备状态」不一致。
  - 保留 `latestActiveCode` 的 `FOR UPDATE`。
- 测试：
  - 新增 `backend/counseling-app/src/test/java/com/mindsafe/DeviceBindAtomicityIT.java`（2 例，真实 PostgreSQL + Spring 事务代理）：① 3 次错误计数逐次落库、第 3 次写 `locked_until`、锁定期内正确码亦被拒且无绑定；② 12 轮双验证码并发绑定，每轮恰好 1 成功/1 拒绝、1 条 ACTIVE 绑定、1 个已消费验证码、设备状态 ONLINE_BOUND。
  - `DeviceServiceTest` 新增 2 例（共 33 tests）：`bind` 的 `@Transactional(noRollbackFor = BizException.class)` 反射断言；锁定后重读为已绑定设备时直接拒绝且不查询验证码/不写绑定。

## 三、验证结果

- 红：`DeviceBindAtomicityIT` 对旧实现 **2 failures / 0 errors**（`expected: 1 but was: 0`；`expected: 1L but was: 2L`，第 0 轮即复现）。
- 定向绿：`DeviceServiceTest` **33/33** + `TocDeviceServiceTest` **9/9** = 42/42。
- 后端全量单测（隔离副本离线 `mvn -o test`）：**2683 tests，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 531 / service 1418 / api 604 / app 12；较上轮 2681 +2）。
- 真实 PostgreSQL 集成（隔离 PG 15.17，48/50 迁移跳过依赖 pgvector 的 V24/V30；临时隔离 Redis 7 容器 + SSH 隧道）：
  - `DeviceBindAtomicityIT` **2/2**（初跑 + 两批回归共 3 次绿）；
  - DB-only 批：`TrialInviteCodeAtomicityIT` 2/2、`TocPostgresIntegrationIT` 7/7、`ParentAuthFlowIT` 1/1、`DataRetentionCleanupIT` 2/2、`DeviceBindAtomicityIT` 2/2（该批在未启 Redis 时 `AuthFlowIT` 报 2 例 `RedisConnectionFailureException` 环境性失败，非代码失败；随后启临时 Redis 重跑通过）；
  - PG+Redis 批：`DeviceBindAtomicityIT` 2/2、`AuthFlowIT` 6/6、`GuardianConsentFlowIT` 6/6、`TrialInviteCodeAtomicityIT` 2/2、`RedisAtomicityIT` 8/8、`PhoneVerificationRedisIT` 3/3、`TocRedisIntegrationIT` 4/4 → **31/31 passed，BUILD SUCCESS**。
- 隔离与清理：本轮隔离目录 `/private/tmp/mindsafe-device-bind-CjZAM7`（rsync 拷贝 `backend/`+`data/`，无符号链接；APFS clone `~/.m2/repository`；`HOME`/`TMPDIR`/`-Dmaven.repo.local`/`-Djava.io.tmpdir`/`-Duser.home` 全重定向）；临时 Redis 容器 `mindsafe-it-redis-devbind-d56e62` 已删除（`RESIDUAL=0`）、SSH 隧道已退出、隔离 PG 已停止、端口 62517/62518 CLOSED、隔离目录已删除 ABSENT；生产 5 个 `mindsafe-*` 容器未触碰（仍 healthy）；原树 `backend/counseling-service/target` mtime 仍为 2026-12-20 22:35:50 未变。

## 四、限制与后续

- 本地隔离 PG 跳过 V24/V30（本机无 pgvector）；推送后 CI 将在 PostgreSQL 16 + pgvector 完整 50 迁移下复跑全部 failsafe IT。
- 本次仅本地提交，**未推送、未部署**；生产部署需负责人另行批准。
- 本轮未改动的相邻面（记录备查）：`createBindCode` 仍非事务、无设备行锁（与 bind 交错仅可能多生成一条 5 分钟内失效的未用验证码，绑定仍受设备行锁与 isBound 校验）；`reportOnline` 状态回写未纳入设备行锁；`DeviceServiceTest` 为 Mockito 单测，锁语义由 `DeviceBindAtomicityIT` 在真实 PG 并发下验证。

## 五、变更文件

- `backend/counseling-service/src/main/java/com/mindsafe/service/device/DeviceService.java`
- `backend/counseling-service/src/test/java/com/mindsafe/service/device/DeviceServiceTest.java`
- `backend/counseling-app/src/test/java/com/mindsafe/DeviceBindAtomicityIT.java`（新增）
- 文档同步：本报告 + `CHANGELOG.md`、`design/BEACON.md`、`design/TASK-TRACKER.md`、`design/05_系统测试指导.md`、`reports/commercial-readiness-2026-12-26.md`、`reports/toc-commercial-release-push-2026-12-26.md`（DOC-199）
