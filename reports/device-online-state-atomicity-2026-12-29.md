# 设备在线状态回写与绑定态变更并发原子性修复（2026-12-29，TOC-054 / DOC-201）

> 任务来源：负责人「继续推进商用准备中可在本地完成的事项」（2026-12-29）。
> 范围：承接 TOC-053（`reports/device-bind-atomicity-2026-12-29.md`）记录「未改动的相邻面」，加固 `DeviceService.reportOnline` / `createBindCode` 与 `DeviceMapper`（设备状态机）；无数据库 schema/Flyway 迁移、无 API 响应形状变更、无配置/密钥变更；未推送、未部署；本记录不含任何密钥或真实个人信息。

## 一、缺陷与证据

### 1.1 reportOnline 无锁读改写覆盖 bind/unbind/factoryReset 状态（丢失更新）

- `DeviceService.reportOnline` 无事务、无行锁：先无锁读取 `device.status` 计算 `bound`，再 `updateById` 整行回写 `status = bound ? ONLINE_BOUND : ONLINE_UNBOUND`。而 `bind`/`unbind`/`factoryReset`（TOC-053 起）均以设备行锁（`SELECT ... FOR UPDATE`）串行化——不带锁的 `reportOnline` 不受该锁约束，交错时发生丢失更新：
  - **与 bind 交错**：reportOnline 读到旧的 `ONLINE_UNBOUND`（bound=false）→ bind 持锁提交（ACTIVE 绑定 + `ONLINE_BOUND`）→ reportOnline 回写 `ONLINE_UNBOUND`。终态「ACTIVE 绑定 + 设备 ONLINE_UNBOUND」：`pullConfig` 仅当设备 `ONLINE_BOUND` 时下发孩子/偏好，已绑定设备不再获得配置；之后回连持续读到 `ONLINE_UNBOUND` 无法自愈。
  - **与 unbind 交错**：reportOnline 读到旧的 `ONLINE_BOUND`（bound=true）→ unbind 持锁提交（绑定 UNBOUND + `ONLINE_UNBOUND`）→ reportOnline 回写 `ONLINE_BOUND`。终态「无 ACTIVE 绑定 + 设备 ONLINE_BOUND」：`isBound` 因状态返回 true → `createBindCode`/`bind` 永久拒绝「设备已绑定」，设备成为「无法重新绑定」的僵死态，需手工改库。
  - **与 factoryReset 交错**：同 unbind，回写复活 `ONLINE_BOUND`（无任何绑定却已绑定）。
- **红测证据**（隔离 PostgreSQL 15 + Spring 事务代理，`DeviceStateAtomicityIT` 对旧实现实跑）：
  - `reportOnlineDuringBindKeepsOnlineBound`：`expected: "ONLINE_BOUND" but was: "ONLINE_UNBOUND"`；
  - `reportOnlineDuringUnbindDoesNotResurrectBoundStatus`：`expected: "ONLINE_UNBOUND" but was: "ONLINE_BOUND"`；
  - `reportOnlineDuringFactoryResetDoesNotResurrectBoundStatus`：`expected: "ONLINE_UNBOUND" but was: "ONLINE_BOUND"`。

### 1.2 createBindCode 无锁读取绑定态（与并发 bind 交错仍生成验证码）

- `createBindCode` 无事务、无设备行锁：无锁 `requireDevice` + `isBound` 通过后插入验证码。与并发 bind 交错时：bind 提交后，createBindCode 仍为已绑定设备生成并返回一条明文 6 位验证码（设备语音播报，但用户据此绑定会被「设备已绑定」拒绝）。
- **红测证据**：`createBindCodeDuringBindRejectedAfterLock` 返回 `LinkedHashMap {"code": "...", ...}` 而非 `BizException`（期望含「已绑定」）。

### 1.3 并发首次上线撞唯一约束抛 DuplicateKeyException（500）

- `reportOnline` 首次注册路径「无锁 `findByCode` → `selectCount(sn)` → `insert`」：两个并发首次上报（同一 device_code/sn）同时通过检查后，后到插入撞 `uk_device_code`/`uk_device_sn` 抛 `DuplicateKeyException`（落兜底 500），而非业务异常；设备端固件会循环重试（`dev_report_online` rc=-1）。
- **红测证据**：`concurrentFirstReportOnlineConflictReturnsBizException`：`org.springframework.dao.DuplicateKeyException: ... duplicate key value violates unique constraint "uk_device_code"` 而非 `BizException`。

## 二、修复内容

- `DeviceMapper.insertIfAbsent(Device)`（新增，`@Insert`）：`INSERT INTO tenant_template.device (...) VALUES (...) ON CONFLICT DO NOTHING`，返回 1=插入成功、0=唯一约束冲突（不抛异常）。
- `DeviceService.reportOnline`：
  - 改 `@Transactional`：先 `findDeviceForUpdate(deviceCode)`（`SELECT ... FOR UPDATE`，不存在返回 null）锁定设备行——与 bind/unbind/factoryReset 共用同一把设备行锁；行锁内读取的绑定态为最新已提交版本。
  - 首次注册插入改用 `insertIfAbsent`：返回 1 → 新设备注册路径（状态 `ONLINE_UNBOUND`）；返回 0 → 等胜者事务提交后再次 `findDeviceForUpdate` 锁定重读，按既有「已存在设备」规则校验 token（不降低 AUDIT-DEEP-002 P0-1 的回连 token 要求；原唯一约束 500 改为业务异常）。若重读不到设备（SN 被其他设备码占用）仍抛「该 SN 已被其他设备码占用」。
  - 已存在设备路径：`bound = isBound(device)`（按行锁内最新状态 + ACTIVE 绑定计数判定，兼容历史不一致状态自愈）；状态更新与 `securityService.issueCredentials` 同事务提交（原可能状态回写成功而凭证签发失败留下部分状态）。
- `DeviceService.createBindCode`：改 `@Transactional` + `requireDeviceForUpdate`，与 bind/unbind/factoryReset 同锁设备行（bind 提交后等锁重读为已绑定 → 拒绝生成验证码）。
- 抽出 `findDeviceForUpdate`（可为空）供 `reportOnline` 与 `requireDeviceForUpdate` 复用（DRY）。
- 测试：
  - 新增 `backend/counseling-app/src/test/java/com/mindsafe/DeviceStateAtomicityIT.java`（5 例，真实 PostgreSQL + Spring 事务代理）：用 `TransactionTemplate` 持有未提交的 bind/unbind/factoryReset 事务（设备行锁被持有、状态更新未提交），另一线程并发调用 reportOnline/createBindCode，确定性复现交错窗口；另以未提交插入模拟并发首次上线冲突。
  - `DeviceServiceTest` 新增 3 例（共 36 tests）：并发首次上线插入冲突后锁定重读、无 token 按 BizException 拒绝；行锁内状态未绑定但存在 ACTIVE 绑定 → 回写 `ONLINE_BOUND`；`reportOnline`/`createBindCode` 声明 `@Transactional`（行锁生效前提）。首次注册单测适配 `insertIfAbsent`。

## 三、验证结果

- 红：`DeviceStateAtomicityIT` 对旧实现 **5 failures / 0 errors**（`expected: "ONLINE_BOUND" but was: "ONLINE_UNBOUND"`；`expected: "ONLINE_UNBOUND" but was: "ONLINE_BOUND"` ×2；`DuplicateKeyException uk_device_code` 而非 `BizException`；createBindCode 返回 `LinkedHashMap` 而非 `BizException`）。
- 定向绿：`DeviceServiceTest` **36/36**（较上轮 33 +3）。
- 后端全量单测（隔离副本离线 `mvn -o test`）：**2686 tests，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 531 / service 1421 / api 604 / app 12；较上轮 2683 +3）。
- 真实 PostgreSQL 集成（隔离 PG 15.17，48/50 迁移跳过依赖 pgvector 的 V24/V30；无 Redis）：
  - `DeviceStateAtomicityIT` **5/5**（红 5 failures → 绿）；
  - 同批回归：`DeviceBindAtomicityIT` 2/2、`TrialInviteCodeAtomicityIT` 2/2、`TocPostgresIntegrationIT` 7/7、`ParentAuthFlowIT` 1/1、`DataRetentionCleanupIT` 2/2 → 合计 **19/19 passed，BUILD SUCCESS**。
- 隔离与清理：本轮隔离目录 `/private/tmp/mindsafe-device-state-O0uaDC`（rsync 拷贝 `backend/`+`data/`，符号链接 0 个；`cp -cR` 克隆 `~/.m2/repository` 2968 文件；`HOME`/`TMPDIR`/`-Dmaven.repo.local`/`-Djava.io.tmpdir`/`-Duser.home` 全重定向）；隔离 PG 15 端口 62519 已停止（端口无监听）、隔离目录已删除 ABSENT、无 `/private/tmp/mindsafe-*` 遗留；未连接/触碰生产或真实数据；原树 `backend/counseling-service/target` mtime 仍为 2026-12-20 22:35:50 未变。

## 四、限制与后续

- 本地隔离 PG 跳过 V24/V30（本机无 pgvector）；推送后 CI 将在 PostgreSQL 16 + pgvector 完整 50 迁移下复跑全部 failsafe IT。
- 本次仅本地提交，**未推送、未部署**；生产部署需负责人另行批准。
- 本轮未改动的相邻面（记录备查）：
  - 并发首次上线中失败方仍按既有 token 规则返回 401「设备回连需携带有效设备 token」（不降低 AUDIT-DEEP-002 P0-1 的回连 token 校验）；固件首次注册响应丢失后以空 token 重试的信任边界语义（当前固件仅在有 token 且 401 时走续期）需负责人决策，本轮未改固件/协议。
  - `renewCredentials` 与 `reportOnline` 并发轮换凭证（last-writer-wins，先返回方凭证可能立即失效）未纳入设备行锁。
  - `heartbeat`/`reportStatus` 仅更新 `last_online_at`/`firmware_version`，不回写 `status`，与行锁无冲突。

## 五、变更文件

- `backend/counseling-domain/src/main/java/com/mindsafe/domain/mapper/DeviceMapper.java`
- `backend/counseling-service/src/main/java/com/mindsafe/service/device/DeviceService.java`
- `backend/counseling-service/src/test/java/com/mindsafe/service/device/DeviceServiceTest.java`
- `backend/counseling-app/src/test/java/com/mindsafe/DeviceStateAtomicityIT.java`（新增）
- 文档同步：本报告 + `CHANGELOG.md`、`design/BEACON.md`、`design/TASK-TRACKER.md`、`design/05_系统测试指导.md`、`reports/commercial-readiness-2026-12-26.md`、`reports/toc-commercial-release-push-2026-12-26.md`（DOC-201）
