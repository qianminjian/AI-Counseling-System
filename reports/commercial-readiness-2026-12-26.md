# 全项目正式商用准备评估、基线与推进计划（2026-12-26，DOC-147 / COMM-READY-001）

> 范围：整个项目（toB 校园版 + toC 家庭版/波波小伙伴 + 硬件终端）正式商用准备，不仅限 To C。
> 依据：本轮实际代码/配置/测试/文档核对、隔离副本本地实跑基线、历史 CI/远程 UAT 记录与设计/合规台账。**本地验证不代表生产就绪；历史 CI/UAT 结果引用为历史记录，本轮未重跑、未访问生产/真实数据、未推送/部署/发布、未安装/下载软件。**
> 假设：① 商用目标包含 toB 进校与 toC 家庭版（硬件终端按 doing/101 计划纳入，但其真机验证依赖板卡）；② 外部审批等待周期不计入下面的「人日」工程量，单独列在外部依赖与周期中；③ 人日为熟悉项目的一名工程师/产品/法务配合的粗略区间，不含采购成本；④ 未发现独立性能压测/渗透测试报告，相关验收需另行补足（或确认是否由既有 CI/运维报告替代）。

> **2026-12-26 后续执行（DOC-159 / OPS-PROD-001）**：已按负责人指令执行生产环境技术复建、备份卷/cron/隔离恢复演练、安全加固、真实环境 UAT 复测（远程独立项目 `mindsafe` 最新 `2b5039f1` 部署 healthy；备份+恢复演练通过；UAT smoke 32/32 + 模拟器 PASS=64 FAIL=0；回滚素材保留）；root/云安全组/WAF/SSH/全量 nginx 安全头与生产路由、正式发布审批/合规/SMS/加密/硬件门禁、DB 合成残留清理与异地备份仍阻塞/待办；详见 `reports/production-rebuild-ops-2026-12-26.md`。本报告前文为执行前基线快照。
> **2026-12-27 追加（DOC-167~172 / TOC-UP-032~037）**：继续推进 ToC 本地可完成项——隐私删除解绑事务 `noRollbackFor`、验证码 Lua 原子消费、档案更新并发删除 0 行守卫、档案/设备页异步回调 ref、绑定验证码失败重试；隔离 mktemp 副本红→绿，后端全量 **2643 tests**（0 failures/0 errors/0 skipped）、parent-h5 **28 文件 285 tests** + tsc + lint + build + coverage 四维度 ≥80%（92.43/85.56/87.55/94.88）全绿，四端 **1546 tests**；外部阻塞清单不变。
> **2026-12-27 集成复核（TOC-INT-001 / DOC-173）**：新增 `TocPostgresIntegrationIT`，在隔离本地 PostgreSQL 15.17（`CI_DB_URL` 模式，48/50 迁移跳过 pgvector 的 V24/V30）+ Spring Boot 真实事务代理下 5/5 通过（恢复出厂清空 server_url、档案清空与更新 0 行、unbind 业务异常不回滚外层事务、对照回退 noRollbackFor 复现 UnexpectedRollbackException、隐私删除跨表提交、偏好显式置 null）；后端单测仍 2643；本机无 Redis（TOC-UP-033 Lua 仅 Mockito）、无 pgvector/完整 Flyway/CI 复核；隔离副本已停止清理 ABSENT。
> **2026-12-27 正式发布技术实施与合规交付（TOC-UP-038/039，OPS-REL-001，COMP-DELIV-001 / DOC-174~177）**：`report/online` 信任边界（SN↔deviceCode 派生一致/SN≤32/已登记 SN 一致）已实施；四端 AI 生成内容显式标识已上线；生产完成最新后端+四端前端部署、宿主 nginx 全量路由与 `/parent/` 等安全头、`ENCRYPTION_ENABLED=true` 启用（回填 45 行后换新库 50 迁移、无 UAT 残留）、SSH 低风险加固，UAT 模拟器 PASS=64；后端单测 2646、四端前端 1548；`compliance/` 法务/备案草案交付（非法律意见，待律师/负责人/机构）；云安全组/WAF 无云凭据未做、异地备份按负责人决定不做（风险接受）、真实短信 logging、硬件真机待板卡。详见 `reports/production-release-ops-2026-12-27.md` 等 4 份报告。
> **2026-12-27 后续（OPS-BACKUP-001 / DOC-178）**：负责人回复「按建议执行」后已实施异机加密备份（DB dump + ENCRYPTION_*，GPG AES-256/Keychain/SHA-256 校验，本机每日 launchd）与每月离线恢复演练（flyway=50/计数 PASS，launchd exit 0）；详见 `reports/offsite-encrypted-backup-2026-12-27.md`。
> **2026-12-27 追加（TOC-UP-040/041，DOC-179/180）**：本地可完成项——观察合并乐观版本+重试、偏好保存/解绑并发防残留；隔离副本红→绿，后端全量 **2650 tests**（0 failures/0 errors/0 skipped）、本地 PG15 集成 **6/6**；无 schema/API 变更；本地提交未推送/未部署（待批准）。
> **2026-12-27 追加（TOC-INT-002，DOC-181）**：真实 Redis 集成复核——`TocRedisIntegrationIT` 3/3 在隔离 PG15 + 临时隔离 Redis7 容器（SSH 隧道）通过，验证 TOC-UP-028/033 真实 Redis 行为；资源已清理；本地提交未推送。
> **2026-12-27 追加（TOC-UP-042/043，DOC-182/183）**：档案页保存在途切换编辑误清空/保存删除竞态修复（parent-h5 287 测试）；认证限流 Lua 原子 INCR+EXPIRE（后端 2651 单测、真实 Redis 集成 4/4、PG 集成 6/6）；本地提交未推送。
> **2026-12-27 追加（TOC-UP-044/045，DOC-184/185）**：**P0** 修复启用字段加密后 toC 手机号等值检索失效（随机 IV → 确定性密文 `v{n}d:` + 启动回填归一化；后端全量 2661 单测、真实 PG 集成 7/7、Redis 集成 4/4）；parent-h5 登录页迟到验证码响应/改号状态清理（parent-h5 290 测试，四端 1553）；**部署前生产（ENCRYPTION_ENABLED=true）toC 登录受该缺陷影响，需批准推送/部署**；本地提交未推送。
> **2026-12-27 追加（COMP-INT-001 / DOC-187）**：补齐 P1-1 验证缺口——新增 `DataRetentionCleanupIT`（`*IT`）2 例，在隔离 PG15（48/50 迁移跳过 pgvector 的 V24/V30）+ Spring 上下文中验证 `DataRetentionCleanupJob` 180/365 清理规则、撤回学生优先清理、系统级审计（tenant_id NULL）@Async 真实落库、同意撤回全流程/幂等；实跑 2/2 + 负向对照（保留天数 99999）复现失败，与 `TocPostgresIntegrationIT` 同库 9/9；后端全量单测 2661 tests 0 failures/0 errors/0 skipped；无生产代码/schema/API 变更；已推送 `567b9b53`，CI run 52099913240 success（PG16.16 全 50 迁移下 2/2、failsafe IT 43/43）；报告 `reports/data-retention-cleanup-pg-it-2026-12-27.md`。
> **2026-12-27 追加（TOC-UP-046/047，DOC-188）**：parent-h5 校园家长端本地代码审查修复——同意管理页撤回在途 `withdrawingRef` 防重入/撤回中禁用取消与切换孩子；登录注册页提交 `submittingRef` 同步防重（覆盖 `onClick` 与 form `onSubmit` 双路径及快速双击）；隔离副本红 2 failed→定向 37 + parent-h5 全量 28 文件 293 测试 + tsc/lint/build/coverage 四维 ≥80%（92.75/85.81/88.15/95.20）全绿；四端 1556 测试；无后端/API/schema 变更；本地提交未推送。
> **2026-12-27 追加（TOC-048，DOC-189）**：校园家长端家庭码注册安全修复——已注册手机号追加绑定新孩子必须校验原密码（修复仅凭同租户家庭码+已注册手机号+任意密码接管既有家长账号的高危缺陷）；并发注册/追加绑定唯一约束冲突转业务错误（原 500）；红 3 failures/13→绿 13/13，后端全量 2664 tests 0 failures/0 errors/0 skipped；新增 `ParentAuthFlowIT`（HTTP+真实 PG）1/1 + 负向对照复现 200 失败 + 三 IT 同库 10/10；无 schema/API 变更；本地提交未推送。
> **2026-12-27 部署（OPS-REL-003，DOC-190）**：按负责人批准推送 `90546567`/`0dc54223`（CI run 52102904477 success：ParentAuthFlowIT 1/1、failsafe IT 44、覆盖率 91%/90%）并部署生产——backend 新镜像 `sha256:6850101e` healthy（加密启用、回填 total=0）+ parent-h5 `0c2d2ce0`（24 文件 md5 一致）；生产定向验证：首次注册 200→错误密码 400/10002 不签发 token 不绑定→原密码追加第二孩 200 同一 parentId，临时数据清理恢复基线（parent_accounts=0/links=0/users=4）；回滚素材保留；详见 `reports/production-deploy-parent-auth-2026-12-27.md`。
> **2026-12-27 追加（TOC-049，DOC-191）**：toB 手机验证码服务并发原子性加固——`PhoneVerificationService.sendCode` 改 Redis `setIfAbsent` 原子抢占 60s 冷却键并失败释放；`verifyCode` 改 Lua compare-and-delete 原子消费；红 3 failures+2 errors/9→9/9，后端全量 2669 tests 0 failures/0 errors/0 skipped；新增 `PhoneVerificationRedisIT`（真实 Redis 7 + 隔离 PG15）3/3，与 `GuardianConsentFlowIT` 同批 9/9；无 schema/API 变更；隔离资源已清理；本地提交未推送。
> **2026-12-27 部署（OPS-REL-004，DOC-192）**：按负责人批准推送 `940d9acd`/`7f723a5b`（CI run 52105393512 success：PhoneVerificationRedisIT 3/3、failsafe IT 47、覆盖率 91%/90%）并部署生产——backend 新镜像 `sha256:1ea759d0` healthy（加密启用、回填 total=0）；生产定向验证合成试用儿童注册 200 → 并发两次监护人同意短信 `[200,400]`（400/10002「发送过于频繁」）证明 setIfAbsent 原子冷却生产生效，临时数据清理恢复基线（users=4/consent_records=0/audit_logs=1/DEMO2026 used_count=0）；回滚素材保留；详见 `reports/production-deploy-sms-atomic-2026-12-27.md`。
> **2026-12-28 追加（TOC-050，DOC-193）**：后端 Redis 原子性收口——toB/toC 验证码校验改单 Lua 脚本原子执行（失败计数+比对+消费+第 5 次失败即时废码；修复 toB attempts 并发丢更新绕过，旧实现真实 Redis 负向对照 2/2 红），验证码写入+清旧计数原子；RateLimiter/UsageTimeLimitService/LoginLockoutService 原子 INCR(+BY)+首次 EXPIRE/PEXPIRE；RedisChatMemoryRepository 原子写+PEXPIRE；红 24 failures+4 errors→定向 75/75、后端全量 2675 tests 0 failures/0 errors/0 skipped；新增 RedisAtomicityIT 真实 Redis 7 7/7 + 同批 20/20；无 schema/API 变更；隔离资源已清理；本地提交未推送；报告 reports/redis-atomicity-hardening-2026-12-28.md
> **2026-12-28 部署（OPS-REL-005，DOC-194）**：按负责人批准推送 `df617526`/`40d2793c`（CI run 52237334322 success：RedisAtomicityIT 7/7、failsafe IT 54、覆盖率 91%/90%）并部署生产——backend 新镜像 `sha256:dde88875` healthy（加密启用、回填 total=0）；生产定向验证 ToC 第 5 次错误即时废码/正确码注册 200/重放 400 + toB 并发同意 [200,400] 原子冷却/8 线程并发错误确认全 401 且正确码被拒，临时数据清理恢复基线（toc_family_accounts=0/users=4/consent_records=0/audit_logs=2/DEMO2026 used_count=0）；回滚素材保留；详见 `reports/production-deploy-redis-atomic-2026-12-28.md`。
> **2026-12-28 追加（TOC-051，DOC-195）**：Refresh Token 轮换并发重放修复——`TokenBlacklistService.consumeIfActive` 以 Redis SET NX PX 原子消费旧 jti，`AuthController.refresh` 用原子消费替代 `isBlacklisted` + 签发后 `blacklist` 两步（并发同一 refresh token 原可同时换发多组新令牌）；红 1 failure（expected 1 but was 2）→ 定向 8/8 + 34/34、后端全量 2680 tests 0 failures/0 errors/0 skipped；真实 Redis 7 IT 8/8 + 同批 21/21；无 schema/API 变更；隔离资源已清理；本地提交未推送；报告 reports/refresh-token-rotation-race-2026-12-28.md
> **2026-12-29 部署（OPS-REL-006，DOC-196）**：按负责人批准推送 `f77b52f8`/`ee2bb2f9`（CI run 52419821613 success：RedisAtomicityIT 8/8、failsafe IT 55、覆盖率 91%/90%）并部署生产——backend 新镜像 `sha256:a1cb95aa` healthy（加密启用、回填 total=0）；生产定向验证 8 线程并发 refresh 同一 token 仅 1 成功 + 7 拒绝 401 code=20001、旧 token 重放 401、新 token 单次轮换 200/再重放 401，临时账号清理恢复基线（toc_family_accounts=0/users=4/consent_records=0/audit_logs=2/DEMO2026 used_count=0）；回滚素材保留；详见 `reports/production-deploy-refresh-atomic-2026-12-29.md`。
> **2026-12-29 追加（TOC-052，DOC-197）**：试用邀请码并发消费原子性修复——`TrialInviteCodeMapper.consumeOne` 以条件 UPDATE（行锁串行化）原子消费邀请码：仅 有效+未过期+未绑定+未用尽 的请求影响 1 行，单次码同 SQL 绑定 userId、used_count SQL 内自增；`TrialAuthService.doRegisterTrialUser` 消费失败即 20005 不建用户并移除尾部 `updateById` 读改写（修复并发注册单次码被多人使用/共享码超上限且计数丢失更新）；红 IT 2 failures（单次码 1 vs 5、共享码 3 vs 12）→ 绿 2/2 + TrialAuthServiceTest 17/17、后端全量 2681 tests 0 failures/0 errors/0 skipped；真实 PG15 + Redis 7 同批 29/29；无 schema/API 形状/配置变更；隔离资源已清理；本地提交未推送；报告 reports/trial-invite-code-atomicity-2026-12-29.md
> **2026-12-29 部署（OPS-REL-007，DOC-198）**：按负责人批准推送 `43679ace`/`63330d9a`（CI run 52443956646 success：单元 2681、PG16 Flyway 50 迁移、TrialInviteCodeAtomicityIT 2/2、failsafe IT 57、覆盖率 91%/90%）并部署生产——backend 新镜像 `sha256:7f77684b` healthy（加密启用、回填 total=0）；生产定向验证 临时合成单次码 8 并发仅 1 成功（7 拒绝 400）+ used_count=1/bound/重放 400、共享码 max_uses=3 12 并发恰好 3 成功（9 拒绝 400 code=20005）+ used_count=3/重放 400，清理合成用户 4/同意 8/邀请码 2 恢复基线（users=4/consent_records=0/audit_logs=3/trial_invite_codes=4/DEMO2026=100:0:active）；回滚素材保留；详见 `reports/production-deploy-invite-atomic-2026-12-29.md`。
> **2026-12-29 追加（TOC-053，DOC-199）**：设备绑定验证码失败计数回滚与并发绑定竞态修复——`DeviceService.bind` 改 `@Transactional(noRollbackFor = BizException.class)` 使 fail_count/locked_until 落库（原默认回滚致 3 次失败锁定失效），并新增 `requireDeviceForUpdate`（`SELECT ... FOR UPDATE` 设备行锁，bind/unbind/factoryReset 统一串行化，修复双未使用验证码并发绑定产生双 ACTIVE 绑定）；新增 `DeviceBindAtomicityIT` 红 2 failures（fail_count 1 vs 0、并发成功 1 vs 2）→ 绿 2/2、DeviceServiceTest 33/33、后端全量 2683 tests 0 failures/0 errors/0 skipped；真实 PG15 + Redis 7 批 31/31；无 schema/API 变更；隔离资源已清理；本地提交未推送；报告 `reports/device-bind-atomicity-2026-12-29.md`
> **2026-12-31 部署（OPS-REL-010，DOC-204）**：按负责人批准推送 `49804529`/`508b87fe`（含祖先 `c23500b9`；CI run 52939489401 success：单元 2686、PG16.16 Flyway 50 迁移、UsageCollectorPostgresIT 2/2、failsafe IT 66、覆盖率 91%/90%）并部署生产——backend 新镜像 `sha256:d7baee75` healthy（加密启用、启动 11.812s、回填 total=0）；部署后首个 30 分钟 cron 边界 `2026-12-31T10:00:00Z` 定时任务按节奏执行且 `UsageCollector`/调度异常/PSQLException 日志计数 0（部署前 48h 98 条），ERROR=1 仅既有 SMS-DEV-ONLY；DB 只读复核 `usage_events=0/model_call_logs=0`、其余基线一致；回滚素材保留；详见 `reports/production-deploy-usage-collector-2026-12-31.md`。
> **2026-12-29 追加（TOC-055，DOC-203）**：计量采集定时任务时间参数绑定修复——部署巡检发现既有 `UsageCollector.collectLlmCalls`/`collectActiveStudents` 直接将 `java.time.Instant` 传给 `JdbcTemplate.update`，pgjdbc 无法推断 SQL 类型（生产每 30 分钟 `BadSqlGrammarException`/`PSQLException: Can't infer the SQL type to use for an instance of java.time.Instant`），`usage_events` 从未写入；修复为 JDBC 4.2 UTC `OffsetDateTime`，SQL/窗口语义不变；`UsageCollectorTest` 断言参数类型（红 2 failures）+ 新增 `UsageCollectorPostgresIT` 2 例（红 2 errors → 绿 2/2）、后端全量 2686 tests 0 failures/0 errors/0 skipped、真实 PG15 同批 21/21；`application-test.yml` 禁用 usage-collector cron；无 schema/API/生产配置变更；隔离资源已清理；本地提交未推送；活跃学生快照口径（design/07 近 30 天有会话去重数 vs 现实现当日 00:00–00:30）待负责人决策；报告 `reports/usage-collector-instant-binding-2026-12-29.md`。
> **2026-12-29 部署（OPS-REL-009，DOC-202）**：按负责人批准推送 `93c8a039`/`92e8e6f7`（CI run 52490619302 success：单元 2686、PG16.16 Flyway 50 迁移、DeviceStateAtomicityIT 5/5、DeviceBindAtomicityIT 2/2、RedisAtomicityIT 8/8、failsafe IT 64、覆盖率 91%/90%）并部署生产——backend 新镜像 `sha256:33f947ee` healthy（加密启用、启动 11.065s、回填 total=0）；生产定向验证 5 设备×6 并发首次上线每台 1×200+5×401 无 5xx 且 DB 单行 ONLINE_UNBOUND、已绑定 bind-code 400「设备已绑定」、Race A（unbind+6 并发）5 轮终态 ONLINE_UNBOUND/ACTIVE=0、Race B（bind+5 并发）5 轮终态 ONLINE_BOUND/ACTIVE=1，清理临时数据恢复基线 `toc_family_accounts=0/device=0/device_bindings=0/device_bind_codes=0/users=4/consent_records=0/audit_logs=3/trial_invite_codes=4`；部署巡检发现既有 `UsageCollector` 定时任务 `Instant` 绑定失败（另立 TOC-055/DOC-203 本地修复）；回滚素材保留；详见 `reports/production-deploy-device-state-2026-12-29.md`。
> **2026-12-29 追加（TOC-054，DOC-201）**：设备在线状态回写与绑定态变更并发原子性修复——`DeviceService.reportOnline`/`createBindCode` 改 `@Transactional` + 设备行锁（`findDeviceForUpdate`/`requireDeviceForUpdate`），修复与 bind/unbind/factoryReset 交错时的状态丢失更新（bind 后覆盖回 ONLINE_UNBOUND；unbind/factoryReset 后复活 ONLINE_BOUND 致无绑定却 isBound=true 永久无法再绑定）及已绑定设备仍生成验证码；首次注册改 `DeviceMapper.insertIfAbsent`（`ON CONFLICT DO NOTHING`）使并发撞唯一约束由 DuplicateKeyException 500 转业务异常（锁定重读按既有 token 规则校验）；新增 `DeviceStateAtomicityIT` 红 5 failures → 绿 5/5、`DeviceServiceTest` 36/36、后端全量 2686 tests 0 failures/0 errors/0 skipped；真实 PG15 同批 19/19；无 schema/API 变更；隔离资源已清理；本地提交未推送；报告 `reports/device-online-state-atomicity-2026-12-29.md`
> **2026-12-29 部署（OPS-REL-008，DOC-200）**：按负责人批准推送 `247c016c`/`422a81a5`（CI run 52469404200 success：单元 2683、PG16 Flyway 50 迁移、DeviceBindAtomicityIT 2/2、failsafe IT 59、覆盖率 91%/90%）并部署生产——backend 新镜像 `sha256:57326ae4` healthy（加密启用、回填 total=0）；生产定向验证 合成 ToC 账号+临时设备 3 次错误码 fail_count=3/locked_until 非空且锁定期内正确码被拒（400 code=10002）、双未使用验证码 3 轮并发绑定每轮 1 成功/1 拒绝且 ACTIVE 绑定=1/已消费码=1，清理临时账号/设备恢复基线 `toc_family_accounts=0/device=0/device_bindings=0/device_bind_codes=0/users=4/consent_records=0/audit_logs=3/trial_invite_codes=4/DEMO2026=100:0:active`；回滚素材保留；详见 `reports/production-deploy-device-bind-2026-12-29.md`。


## 一、本轮结论摘要

1. **产品功能主体已实现，但项目尚不具备直接商用上线条件**：剩余工作主要不是继续堆功能，而是 **外部合规/法务/凭据/硬件/生产环境重建与演练**，以及 **真实数据库/真实设备/生产冒烟等验收验证**。
2. **本地可安全验证的代码基线整体健康**：隔离副本实跑后端 6 模块 **2643 测试 0 失败（0 errors / 0 skipped，BUILD SUCCESS）**；四端前端合计 **1546 测试通过**（admin 64 / parent-h5 285 / student 976 / teacher 221）+ tsc/build/lint(src) 全通过；parent-h5 覆盖率四维度 ≥80%（Statements 92.43% / Branches 85.56% / Functions 87.55% / Lines 94.88%）；17 个 shell 测试套件历史全部通过；voice-service 56 passed/1 skipped；固件宿主单测 63 checks passed（parent-h5 285 为 TOC-UP-035~037 后最终数；后端 2643 为 TOC-UP-032~034 后最终数）。
3. **本机环境限制（不是代码失败，需在 CI/真实环境补验）**：Docker daemon 不可用→未跑 Docker Build Smoke / 真实 PostgreSQL 集成清理演练；tts-service 本地 venv 缺 `dashscope`/`edge-tts`→99 passed/9 failed（环境缺依赖，未联网安装）；真实浏览器/真机硬件 E2E 未执行。
4. **本轮已在本地安全推进并提交 21 项工作**（全部未推送/未部署/未发布）：
   - **TOC-UP-015**（`105d9a09` + docs `496b635d`）：修复 toC 孩子档案编辑清空年龄/性别/兴趣不落库（前端显式 null + 后端显式 SET）。
   - **TOC-UP-016**（`a1bb686b` + docs `b8788017`）：修复 toC 档案页保存/删除并发重复提交、删除编辑中档案残留编辑态、列表迟到响应覆盖。
   - **TOC-UP-017**（`8c59d74f` + docs 本次）：修复 toC 设备页解绑并发重复提交与设备列表迟到响应覆盖。
   - **TEST-ISO-001**（`570818a9` + docs `750143e6`）：4 个 shell 单测固定 `/tmp` 写入改为 `mktemp` + trap，隔离边界问题闭环。
   - **COMP-AUDIT-001**（`b5cfcc45` + docs `8f2230d4`）：完成 design/07 §9 两项 Agent 核对（删除权定时清理任务核对、AI 生成内容标识多端现状核对），更正过时注释/审计文案；法务/负责人决策项已登记未擅自实施。
   - **DOING-CLEANUP-001**（`4e20a6f6`）：核对 design/doing 3 专题；doing/102 技术范围完成并合并归档 `design/his/102...`，doing/100/101 硬件阻塞保留不动并报告。
   - **TOC-UP-018**（`a1f28312` + docs 后续）：toC 隐私控制页删除在途同步锁/取消确认禁用防重复不可逆删除。
   - **TOC-UP-019**（`69c1ebdc` + docs 后续）：toC 成长观察页加载请求序号防切换孩子/卸载后迟到响应覆盖。
   - **TOC-UP-020**（`795008a2` + docs 后续）：设备绑定提交在途锁/按钮禁用与验证码生成取消保护/旧码重置。
   - **TOC-COMM-001**（DOC-153）：`reports/toc-commercial-release-push-2026-12-26.md` 汇总 ToC 商用完成度与外部阻塞。
   - **TOC-UP-021**（`09527588` + docs 本次）：后端设备偏好清空可选字段改显式 SET 允许置 null（后端全量 2634 测试）。
   - **TOC-UP-022**（`8b85e9a8` + docs 本次）：parent-h5 档案页年龄前端校验（`validateTocAge`），parent-h5 28 文件 274 测试 + tsc + lint + build 全绿。
   - **TOC-UP-023**（`5b8319ea` + docs 本次）：parent-h5 档案昵称≤50/兴趣≤500 长度校验对齐后端。
   - **TOC-UP-024**（`5b8319ea` + docs 本次）：parent-h5 设备解绑后关闭当前展开偏好面板并失效在途偏好状态；parent-h5 最终 28 文件 280 测试 + tsc + lint + build 全绿。
   - **TOC-UP-025**（`e52971ef` + docs 本次）：后端设备偏好并发首次保存撞唯一约束回查并转显式 SET 更新。
   - **TOC-UP-026**（`66c344e6` + docs 本次）：后端档案更新年龄精确整数校验（拒绝小数截断/整数溢出回绕）。
   - **TOC-UP-027**（`d360d707` + docs 本次）：恢复出厂显式 SET `server_url=NULL`（修复 updateById 跳过 null）。
   - **TOC-UP-028**（`e5587e90` + docs 本次）：验证码发送使用 Redis `setIfAbsent` 原子冷却键，失败/异常释放并记录日志。
   - **TOC-UP-029**（`0e4c7639` + docs 本次）：parent-h5 成长观察缺少 profileId 分支递增请求序号使在途旧请求失效。
   - **TOC-UP-030**（`0e4c7639` + docs 本次）：parent-h5 隐私控制页删除成功后忽略迟到/卸载后的数据清单响应。
   - **TOC-UP-031**（`d360d707` + docs 本次）：设备解绑/恢复出厂/家庭解绑补齐 `@Transactional` 多写原子性；后端全量 2639 测试、parent-h5 28 文件 282 测试 + tsc + lint + build + coverage 全绿。
   - **TOC-UP-032**（`ba9df33c` + docs 本次）：隐私删除解绑 `noRollbackFor`，避免跳过失败设备触发 rollback-only/UnexpectedRollbackException。
   - **TOC-UP-033**（`498a475e` + docs 本次）：验证码校验 Redis Lua compare-and-delete 原子消费防并发重放。
   - **TOC-UP-034**（`94b6e6a4` + docs 本次）：档案更新并发删除 0 行守卫（RESOURCE_NOT_FOUND 且不重建影子身份）。
   - **TOC-UP-035**（`65e9ccde` + docs 本次）：parent-h5 `toc-profiles` 删除在途切换编辑其他档案不误清空新编辑态。
   - **TOC-UP-036**（`65e9ccde` + docs 本次）：parent-h5 `toc-devices` 解绑在途切换其他设备偏好不误关闭新面板。
   - **TOC-UP-037**（`f3a37b6b` + docs 本次）：设备配置页绑定验证码生成失败展示重试按钮；后端全量 2643 测试、parent-h5 28 文件 285 测试 + tsc/lint/build/coverage 全绿。
5. **关键路径**：企业主体/法务审定（告知同意、隐私政策、AI 标识与 ToC 口径）→ 等保二级/算法备案/教育 App 备案（外部周期 1-3 月/30-60 工作日）→ 生产环境重建与密钥/凭据（含短信/企微/加密启用决策）→ 恢复演练与生产冒烟/E2E → 发布审批。硬件真机验证与上述部分工作可并行，但依赖板卡到位。

## 二、本轮隔离基线验证（真实执行证据）

### 2.1 隔离边界与限制

- 使用 `mktemp -d /private/tmp/mindsafe-commercial-XXXXXX` 原子新建唯一目录 `/private/tmp/mindsafe-commercial-dCAVLI`；复制前端四端源码（排除 `node_modules`/`dist`/`coverage`/`.swc`/`.env*`）、`cp -cR` 克隆四端 `node_modules`、后端源码（排除 `target`/`.env*`/`__pycache__`/`.pytest_cache`）、`~/.m2` 克隆至隔离目录、shell 测试所需 `tests/`/`scripts/`/`deploy/`/根脚本/`DEPLOY-GUIDE.md` 与 `firmware/`。
- 核验隔离副本 116 个符号链接全部指向隔离目录内（外指 0）；所有命令重定向 `HOME`/`XDG_CACHE_HOME`/`XDG_CONFIG_HOME`/`XDG_DATA_HOME`/`TMPDIR`/`npm_config_cache`/`npm_config_userconfig`；前端 `npm_config_offline=true`、后端 `mvn -o -Dmaven.repo.local=<隔离>/home/.m2/repository`、JDK 21.0.11/Maven 3.9.15；Python 使用既有只读 `tmp/venv-voice/bin/python`（`PYTHONDONTWRITEBYTECODE=1`、`-p no:cacheprovider`）。
- **未改动/未覆盖原工作区与预存产物**：测试/构建均在隔离副本执行；`/private/tmp/mindsafe_baseline_path.txt`（清理前复核：40 字节常规文件、nlink=1、非符号链接，创建/修改 2026-12-23 20:57:55）经负责人 2026-12-26 明确要求删除并确认 ABSENT；该文件在本轮此前命令执行前是否存在及历史影响仍无法证明，不确定性保留。前轮遗留目录 `/private/tmp/mindsafe-readiness-baseline.RP7l6h` 经负责人 2026-12-26 要求清理：清理前复核为真实目录（非符号链接）、realpath 一致、内容为副本/日志/缓存（1.4G）、99 个符号链接全部指向目录内（外指 0）；随后删除并确认该路径 ABSENT。本轮隔离目录 `/private/tmp/mindsafe-commercial-dCAVLI` 经负责人 2026-12-26 要求清理：清理前复核为真实目录（非符号链接）、realpath 一致、内容均为本轮创建的副本/日志/缓存（2.4G），130 个符号链接全部指向目录内（外指 0）；随后删除并确认该路径 ABSENT。后续 ToC 推进使用的隔离目录 `/private/tmp/mindsafe-toc-drive-fIaQgk`（mktemp 新建、77 符号链接外指 0、约 535M）同样复核后删除并确认 ABSENT。
- 隔离限制：非 OS 级沙箱，不能绝对证明所有外部缓存路径零触碰；不将本地 mock/单测当作生产联调或上线验证。

### 2.2 本地实跑结果

| 范围 | 结果 | 备注 / 证据 |
|------|------|-------------|
| 后端全量单测（`mvn -o test`） | **2643 tests，0 failures，0 errors，0 skipped；BUILD SUCCESS**（common 46 / domain 72 / ai 530 / service 1380 / api 603 / app 12） | 当前最终状态（含 TOC-UP-032~034，较 DOC-147 基线 2633 +10）；基线（改动前）2631；本地无 DB 集成测试（`*IT` 需 Docker/CI PostgreSQL） |
| admin-web vitest | 23 文件 **64 tests passed** | 隔离副本；基线（本轮未改 admin-web） |
| parent-h5 vitest | 28 文件 **285 tests passed** | 当前最终状态（TOC-UP-035~037 后；DOC-147 基线 266 → TOC-UP-022 274 → TOC-UP-023/024 280 → TOC-UP-029/030 282 → TOC-UP-035~037 285）；`tsc --noEmit`、`oxlint src`、Taro build 与 `vitest run --coverage` 四维度 ≥80% 全绿 |
| student-h5 vitest | 78 文件 **976 tests passed** | 基线（本轮未改 student-h5） |
| teacher-web vitest | 35 文件 **221 tests passed** | 基线（本轮未改 teacher-web） |
| 四端 tsc / build | 全部退出 0 | admin/student/teacher：`tsc` + `vite build`；parent-h5：`tsc --noEmit` + `taro build --type h5`（webpack 5.91.0 compiled with 1 既有体积 warning） |
| 四端 oxlint | `oxlint src` 四端退出 0（仅既有 warning） | 隔离副本缺 `.git` 上下文时直接全目录 `oxlint` 在 admin-web/parent-h5 扫描 `node_modules` 报 exit 1（源码 0 error），属隔离副本环境差异，已在 TOC-UP-015 报告说明 |
| shell 单测 | 16 个 `tests/unit/scripts/*-test.sh` + `tests/unit/backup-common.sh` 共 **17/17 通过** | 修复固定 `/tmp` 后原样运行；`/tmp/vms-real.log` 等 5 个固定路径运行前后均 ABSENT；基线时其中 4 个曾因固定 `/tmp` 风险跳过原样运行，现已修复并原样通过 |
| voice-service pytest | **56 passed, 1 skipped** | 既有 `tmp/venv-voice`，离线无网络请求（mock） |
| tts-service pytest | **99 passed, 9 failed** | 9 个失败均为本地 venv 缺 `dashscope`（及 `edge-tts`）触发 `NameError: ResultCallback`（SDK 缺失路径），`requirements-lite.txt` 未在本地安装；**按边界未联网安装**，属环境缺依赖，需 CI `python-services-test` 覆盖验证 |
| firmware 宿主单测 | **OK: 63 host checks passed** | `firmware/esp32-terminal/tests/run_host_tests.sh`，`cc` + ASan/UBSan，隔离副本/隔离 TMPDIR |
| `tests/e2e/toc-device-sim.py` 语法 | `py_compile` 退出 0 | `PYTHONDONTWRITEBYTECODE=1`，未产生新 `.pyc`（原目录仅既有 2026-12-20 cpython-313.pyc） |
| Docker Build Smoke | **未执行** | 本机 `docker info` 不可用（无 daemon），无法本地跑镜像构建冒烟；历史 CI 2026-12-20 曾通过（见下） |
| 真实性能/渗透测试 | **未见独立报告** | 本轮仓库 `reports/` 检索未见压测/渗透报告；上线前需确认是否补充 |

### 2.3 历史证据（记录引用，本轮未重跑）

- **CI**：`.github/workflows/ci.yml` 含 `backend-build-test`（ubuntu-24.04，PostgreSQL/Redis 服务，`mvn verify`，Schema Snapshot Gate，覆盖率门禁）、`jdk25-smoke`、`python-services-test`（tts/voice matrix）、`shell-tools-test`、`docker-build-smoke`、`dependency-scan`（Trivy backend/frontend）、`frontend-build`（四端）、`notify-failure`；历史记录 **CI run 50627655671 全部 13 job success（2026-12-20）**（见 `reports/ci-remediation-2026-12-20.md` / `design/TASK-TRACKER.md`）。本轮未推送，故无新 CI run。
- **远程 UAT**：历史记录独立项目 `mindsafe`（`https://yun.gxjugu.com`）模拟器 `tests/e2e/toc-device-sim.py --wav` **PASS=64 FAIL=0（2026-12-20）**、backend healthy、voice-service healthy 且真实 WAV ASR/SER 200（见 `reports/toc-release-readiness-2026-12-20.md`）；本轮禁止访问远程/生产，未复测。
- **生产**：生产环境自 2026-11-03/04 起主动下线清理（`/guju/mindsafe` 目录/容器/模型卷移除，nginx 站点停用，`DEPLOY_SSH_KEY` 从 GitHub Secrets 删除且服务器授权公钥撤销）；复建需负责人审批与密钥回补（`DEPLOY-GUIDE.md` 环境下线台账、`design/04_系统部署方案.md` §5.4）。

## 三、按商用上线门槛分域评估

图例：✅ 已完成/本地验证成立；🟡 部分完成或仅历史证据待复验；⛔ 外部阻塞（需用户/外部人员/凭据/审批/硬件）；⬜ 未完成/待验证。

### 3.1 端到端功能（toB + toC + 硬件）

| 项 | 状态 | 证据/说明 | 剩余验收 | 估算人日（本地/团队） |
|----|------|-----------|----------|----------------------|
| toB 校园版核心功能（学生/教师/家长/管理端、对话/风险/预警/报告等） | 🟡 | 代码与测试覆盖（本轮四端 1527 tests + 后端 2633 tests 全绿）；历史 CI/远程 UAT 通过；此前多轮 UAT 修复报告（`reports/UAT缺陷修复报告-20260723.md` 等） | 生产复建后真实校园场景 E2E/UAT + 生产后置冒烟；真实浏览器/移动端走查 | 2-4（+学校/测试资源） |
| toC 家庭版（注册登录/档案/设备/偏好/隐私/成长观察/周报/聊天） | 🟡 | 本轮继续修复 TOC-UP-015 档案清空持久化、TOC-UP-016 档案页并发/过期编辑态、TOC-017 设备解绑并发与列表竞态；parent-h5 266 tests + tsc/build 全绿；历史远程 UAT PASS=64 | 远程 UAT 需在复建/测试环境复跑回归；真机/真实短信/真实设备 E2E | 1-3（+外部条件） |
| 硬件终端（ESP32-S3，波波小伙伴） | ⛔ | 固件主体已实施（`design/doing/101`，2026-12-20 首次 `idf.py build` 通过记录在 `reports/hardware-terminal-implementation-2026-12-20.md`）；本轮宿主单测 63 checks 通过；**无 ESP32-S3 板卡**，HW-008/009/012/013 与 E2E-01~13 未做 | 连接真机烧录/功能/稳定性/网络/音频/SSE/TTS/语音唤醒/多孩切换/断网等真机验证与 E2E；`report/online` 首次注册信任边界设计审批；固件显式 mode UI/IPC 规格 | 4-8（板卡到位后，不含采购等待） |
| 真实支付/计费（若 toC 商业化需线上收款） | ⬜/待确认 | 后端存在租户套餐/权益（`TenantPlanResolver`/`EntitlementFilter`）代码；仓库未发现真实支付渠道接入；需确认 toC 收费模式（学校代收/线下合同/线上支付） | 若需线上支付：渠道选型/接入/对账/退款/合规另有工作包（需负责人确认范围） | 待确认（不在现有估算） |

### 3.2 合规、法务与备案

| 项 | 状态 | 证据/说明 | 验收标准（EARS 口径） | 估算人日/外部周期 |
|----|------|-----------|------------------------|-------------------|
| COMP-001 等保二级测评 | ⛔ | `design/frozen/60`：企业主体未注册为起点，差距评估已完成（design/31）；外部测评 1-3 月 | 测评机构出具报告/整改闭环 | 内部配合 2-5 人日；外部 1-3 月 |
| COMP-002 算法备案（生成式 AI） | ⛔ | `design/frozen/60`；路径已定稿“依托模型方备案 + 接入登记”；需负责人/法务 | 按监管要求完成备案/登记材料与提交 | 内部 1-3 人日；外部周期未知 |
| COMP-003 教育 App 备案 | ⛔ | `design/frozen/60`：进校前提，需学校配合办学资质；周期 30-60 工作日 | 完成教育 App 备案并取得备案号 | 内部配合 1-3 人日；学校/外部 1-3 月 |
| COMP-004 告知同意条款法务审定（含 toC 告知/预警/非诊断口径） | ⛔ | `design/frozen/60`、`design/07` §4.3/§6；`design/his/102 §2.3` 要求正式商用前法务复核告知同意、家长预警文案与「评估」对外口径（红线 #7） | 法务出具意见书并定稿文案；随后同步代码/文档（如涉） | 法务主导；内部改造 1-3 人日 |
| COMP-007 年度合规审计报送 | ⛔ | 上线后 1 年内（流程性） | 按时完成报送与留痕 | 上线后 1-2 人日 |
| COMP-008 字段加密启用决策与执行 | ⛔/⬜ | 代码就绪（V49 扩容、启动回填、密钥生成脚本 `scripts/gen-encryption-key.sh`）；远程 UAT 仍 `ENCRYPTION_ENABLED=false`（历史记录）；需负责人决策 + 密钥治理 + 迁移演练（涉配置/数据迁移，红线 #2/#3） | 决策启用后：离线生成/备份密钥、验证回填与加解密、回滚预案、权限 600 | 1-3 人日（决策后） |
| AI 生成内容标识（design/07 §9 已核对缺口） | ⛔/🟡 | 本轮核对：登录/同意页有 AI 身份与非医疗声明；聊天页/固件/教师端无显式 AI 生成标识；具体适用与文案/位置/元数据待负责人/法务决策（红线 #7） | 法务定稿后按方案落地多端标识 + 测试/文档 | 法务决策后 1-3 人日 |
| 数据留存口径补齐（核对发现） | 🟡/⛔ | 本轮核对：180/365 清理、撤回优先清理已实现；非撤回用户 `emotion_diaries` 等留存口径、未完成超期会话、≤15 工作日人工响应 SOP 待确认；真实 DB 调度落库待演练（`reports/compliance-retention-and-ai-label-audit-2026-12-26.md`） | 负责人/法务确认口径；如需扩展代码 + 集成演练；运营 SOP 落地 | 决策后 1-2 人日 + 0.5 人日演练 |
| 测试账号弱密码与发布清理 | ⬜ | `design/01` §15 测试账号表及发布前删除/重置弱密码检查项；V25/V27 已处理部分历史弱口令，但仍需发布前全量核查 | 发布前删除/脱敏测试账号章节并确认生产无弱口令/测试账号 | 0.5 人日 |

### 3.3 安全与数据隐私

| 项 | 状态 | 证据/说明 | 剩余工作/验收 | 估算人日 |
|----|------|-----------|----------------|----------|
| 认证/权限/租户隔离/隐私删除/同意撤回/令牌失效 | ✅/🟡 | 后端 2634 测试（含 TocAccountGuard/TocDataEraser/TocAuthService 等）；历史远程 UAT 验证隐私删除后旧 token 401；本轮未改认证 | CI/生产复建后复验；安全回归 | 已覆盖，复验 0.5-1 |
| 字段加密与密钥治理 | ⛔/⬜ | 同上 COMP-008；当前 UAT 明文配置 | 决策/启用/回滚演练 | 见 3.2 |
| 审计日志与系统级审计 | ✅/🟡 | V47 `audit_logs.tenant_id` 可空；Job 三条审计路径代码核对；`AuditLogService` 异步写入 | 真实 DB 集成确认异步落库与查询 | 0.5-1 |
| 需求安全测试（渗透/漏洞扫描） | 🟡 | CI `dependency-scan`（Trivy）历史通过；未检索到独立渗透/压测报告 | 确认是否需第三方渗透测试/压测及验收报告 | 待确认（外部/内部 2-5 若实施） |
| 安全组/WAF/主机安全加固 | ⛔/⬜ | `design/04` 有安全组/端口/CSP 配置说明；历史记录显示云服务器残留清理、nginx/主机安全文档待补；需运维/云账号权限 | 云安全组最小暴露、WAF/主机加固方案与执行记录 | 1-3 人日（运维/云权限） |
| 测试隔离卫生（本轮治理） | ✅ | TEST-ISO-001：4 个 shell 单测固定 `/tmp` 改为 mktemp+trap；17/17 原样通过，固定路径 ABSENT | 后续新测试沿用 mktemp/trap 约定 | 已完成 |

### 3.4 外部依赖与凭据（集成/设备）

| 项 | 状态 | 证据/说明 | 解锁条件/验收 | 估算人日（凭据到位后） |
|----|------|-----------|----------------|------------------------|
| BIZ-003 / DEPLOY-010 阿里云短信签名与模板 | ⛔ | `design/frozen/61`；远程 UAT `SMS_PROVIDER=logging`（日志回显）、`MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE` 为空（历史记录）；需企业营业执照/签名模板审核 3-7 天 + 法务文案审核（红线 #7） | 提供阿里云凭证/签名/模板（含 `level` 变量专用预警模板），切 `SMS_PROVIDER=aliyun` 并关闭回显、验证真实短信/告警 | 1-2 |
| BIZ-002 / AUTH-021 企微/钉钉 OAuth | ⛔ | `design/frozen/61`；需企业主体与 corpId/corpSecret；`WECOM_*` 配置空导致 OAuth 501（设计记录） | 提供企业应用凭证并完成登录联调 | 0.5-1 |
| 告警企微应用凭证（OPS-MON-004/frozen/88） | ⛔ | `design/04` §9.4：Alertmanager→企微应用消息需 `WECOM_CORP_ID`/`AGENT_ID`/`SECRET`/`ALERT_TO_USER`；Webhook 业务告警历史上已配置验证 | 提供应用凭证并验证告警通道 | 0.5-1 |
| ESP32-S3 硬件板卡（HW-008/009/012/013） | ⛔ | `design/doing/101`；无板卡 | 负责人提供硬件并安排真机联调 | 见 3.1（4-8） |
| 生产环境重建/发布审批与密钥 | ⛔ | 生产已下线清理（2026-11-03/04），`DEPLOY_SSH_KEY` 已删/公钥撤销；需负责人审批重建、DNS/证书/secret 回补（红线 #4/#6） | 负责人批准复建方案；提供生产服务器访问与密钥；按 `DEPLOY-GUIDE` 复建并通过 CI 门禁/部署冒烟 | 1-3 |
| toC `report/online` 首次注册信任边界设计审批 | ⛔ | `reports/toc-release-readiness-2026-12-20.md` 遗留设计面：首次免 token 自动注册存在抢先注册凭证残留风险；涉协议/固件设计变更需审批 | 负责人决策修复协议（如 SN↔deviceCode 派生校验/配对证明）并实现/回归（若确定 Go） | 1-3 |
| 固件显式 mode 入口（UI/IPC 规格） | ⛔/待定 | 与硬件/产品规格相关 | 规格确认后实现并真机验证 | 1-2 |

### 3.5 运维监控、备份恢复

| 项 | 状态 | 证据/说明 | 验收标准 | 估算人日 |
|----|------|-----------|----------|----------|
| 备份脚本/分层保留/恢复脚本与安全快照 | 🟡 | `deploy/backup.sh`（每日 02:00 cron，日 7/周 4/月 3）、`restore.sh`（恢复前安全快照）、`backup-common.sh`；`tests/unit/backup-common.sh` 通过 | 复建环境后安装 cron、验证备份产生/可读/恢复 | 0.5-1 |
| 远程备份卷遗留 `deploy_dbbackups` 冲突 | ⛔ | `DEPLOY-GUIDE.md` §Step 6 / `reports/toc-release-readiness-2026-12-20.md`：`backup-common.sh` 自动探测 `*_dbbackups` 会优先命中遗留 `deploy_dbbackups`，且 UAT 历史未安装 cron、`REMOTE_BACKUP_HOST` 未设置（记录） | 发版前设置 `BACKUP_VOLUME=mindsafe_dbbackups`（或获批清理旧卷）；配置远程备份主机（如适用）并验证 | 0.5-1（运维动作） |
| 恢复演练记录 | ⬜/⛔ | `DEPLOY-GUIDE.md` 要求每季度至少一次并记录；未检索到本轮前已执行的恢复演练记录 | 在非生产库完成恢复演练，核对 `pg_restore --list` 与关键表行数并写入运维记录 | 0.5-1 |
| 监控/告警/Prometheus/Actuator | 🟡/⛔ | 历史记录存在 Prometheus/Actuator/告警规则 8 条与 SlaEscalationScanner；业务 Webhook 历史验证；应用消息凭证缺失（见 3.4）；生产下线后无在线监控实例 | 复建后 metrics/告警规则/通知通道验证；补告警应用凭证；备份失败/清理失败是否纳入监控需确认 | 1-2 |
| 日志/审计/PII 脱敏 | ✅/🟡 | `PiiDesensitizingAppenderTest` 通过；审计与系统级审计路径核对 | 生产配置与日志留存验证 | 0.5 |

### 3.6 部署发布与运营准备

| 项 | 状态 | 证据/说明 | 验收标准 | 估算人日 |
|----|------|-----------|----------|----------|
| 生产重建与部署发布 | ⛔ | 生产下线；`deploy.sh` 唯一发布通道、CI 门禁、部署计时/审计、后置冒烟存在；需审批/密钥/环境（红线 #4/#6） | 审批后按手册复建，CI 绿灯，部署冒烟通过，post-deploy 检查全部通过 | 1-3 |
| 发布检查清单执行（测试账号/弱密码/文档同步/快照） | ⬜ | `design/01` §15 发布前删除测试账号/重置弱密码；OpenAPI 快照历史已刷新；本轮变更未触 API 形状 | 发布前逐项勾选确认并留痕 | 0.5 |
| 运营准备：学校开通/培训/客服/危机干预 SOP/KB 与 RAG 内容运营 | ⬜/⛔ | 设计文档有功能与流程约定（`design/01` §检查清单：危机干预 SOP 对齐、通知可靠性、数据留存验证等）；实际运营材料/内容发布/培训需业务负责人提供 | 培训材料/开通 SOP/危机干预对齐记录/知识库内容审核发布/客服响应流程 | 3-8（业务/内容配合，非纯工程） |
| toC 对外口径/客服话术/家长沟通材料 | ⛔/⬜ | 依赖 COMP-004 法务复核（his/102 §2.3） | 法务确认后定稿并发布 | 1-2（文案/运营） |

## 四、优先级、依赖与关键路径

### 4.1 优先级清单（P0 = 上线硬门禁；P1 = 上线前必须验证/完成；P2 = 可与上线准备并行或上线后）

**P0（外部为主，需负责人/法务/运维/学校/硬件）**
1. 企业主体注册与合规启动：COMP-001 等保二级、COMP-002 算法备案、COMP-003 教育 App 备案（外部 1-3 月/30-60 工作日，**关键路径外部等待**）。
2. COMP-004 法务审定（告知同意/隐私政策/ToC 告知/预警/非诊断口径/AI 生成内容标识文案与位置）；**红线 #7，AI 不能代决**。
3. 生产环境重建审批与密钥/凭据：服务器访问、`.env`/JWT/DB/Redis/LLM/短信/企微密钥、`DEPLOY_SSH_KEY` 等（红线 #4/#6）；含 COMP-008 加密启用决策（数据迁移类，红线 #2/#3）。
4. BIZ-003 阿里云短信签名/模板（真实预警与验证码）+ BIZ-002 企微 OAuth（如学校端启用）+ 告警企微应用凭证。
5. 备份卷冲突处理 + cron/远程备份 + 恢复演练 + 安全组/WAF/主机加固。
6. ESP32-S3 真机 HW-008/009/012/013 与 E2E-01~13（硬件发布承诺的前提，需板卡）；`report/online` 首次注册信任边界审批。

**P1（可在本地/团队推进或凭据到位后立即执行）**
1. ~~在隔离/CI PostgreSQL 环境执行 `DataRetentionCleanupJob` 真实清理演练与审计落库验证~~（2026-12-27 已由 COMP-INT-001 / DOC-187 `DataRetentionCleanupIT` 在隔离真实 PG 验证 2/2 + 负向对照红，CI 推送后自动执行；cron 定时触发本身未本地演练）；确认非撤回数据留存口径/未完成会话策略（仍需负责人/法务确认）。
2. CI 复跑（推送/触发需用户授权，本轮不推）覆盖 backend `mvn verify`（含 IT/Schema Snapshot/覆盖率）、python tts/voice、Docker Build Smoke、dependency-scan、frontend-build；补本地缺失的 tts 依赖验证环境。
3. 生产部署/恢复/告警演练脚本化验证（`deploy.sh`/`restore.sh`/`service-manager.sh`、备份 cron、远程备份）。
4. 发布前测试账号/弱密码清理与发布检查表执行；OpenAPI/文档同步复核。
5. 持续本地代码审查修复（例如 toC `toc-assessment` 请求竞态、其他页面二次确认/交互细节等剩余小项；`toc-devices` 解绑并发已于 TOC-UP-017 修复）——不阻塞主关键路径，可与外部等待并行。

**P2（上线后/持续运营）**
1. 年度合规审计报送（COMP-007）、持续内容与模型评估、客服/学校运维、性能容量优化、体验优化。

### 4.2 依赖关系与并行/关键路径

```
关键路径（外部审批+发布审批）：
企业主体/法务(COMP-004) ─┬─> 等保二级 COMP-001 ─┐
                          ├─> 算法备案 COMP-002 ─┼─> 生产复建/密钥(审批) ─> 部署冒烟+生产E2E ─> 发布审批 ─> 正式商用
                          └─> 教育App备案 COMP-003 ┘
并行可推进：
  A. 加密启用决策/回滚演练（依赖负责人决策，可先做演练准备）
  B. 短信/企微/告警凭据接入联调（依赖外部凭据）
  C. 备份卷/cron/恢复演练/监控告警联调（依赖生产/测试环境与运维权限）
  D. 硬件真机 HW-008/009/012/013 + E2E-01~13（依赖板卡）
  E. 测试验收补齐：CI 全量（含 Docker/Python/IT）、性能/渗透确认、数据清理演练
  F. 本地可做缺陷修复/测试卫生/文档核对（外部等待期间可持续进行）
```

### 4.3 人日估算汇总（假设见文首）

| 工作包 | 估算人日（内部/团队） | 外部周期/依赖 | 可并行 |
|--------|------------------------|---------------|--------|
| 合规/法务内部配合与定稿落地（COMP-001/002/003/004/007 + AI 标识） | 6-16 | 企业主体、法务、学校、测评/网信/教育部门；1-3 月+30-60 工作日 | 与工程并行，但为关键路径 |
| 加密启用（COMP-008）决策后实施/演练 | 1-3 | 负责人决策、密钥治理 | 并行 |
| 短信/企微/告警凭据接入联调 | 2-4 | 企业主体、阿里云/企微审核/凭据 | 并行 |
| 生产复建 + 部署 + 冒烟 + 发布检查 | 2-4 | 负责人审批、服务器/密钥、CI 放行 | 关键路径尾段 |
| 备份卷/cron/远程备份/恢复演练/监控告警/安全加固 | 2.5-6 | 远程环境权限、云账号 | 并行 |
| 硬件真机验证/E2E/固件待定项 | 5-10 | ESP32-S3 板卡、产品/设计规格 | 并行 |
| 真实环境 E2E/UAT（toB + toC）与性能/渗透确认 | 2-7（+外部） | 学校/测试资源、测试环境、是否需第三方 | 依赖可部署环境 |
| 数据清理演练与留存口径落地 | 1.5-3 | DB/CI 环境、负责人/法务口径 | 并行 |
| 运营准备（培训/SOP/知识库/客服/危机干预对齐） | 3-8（业务配合） | 业务/学校/内容负责人 | 并行 |
| 测试基线与本地小项修复（剩余可选） | 1-3 | 无（本地可做） | 并行 |
| **合计（不含外部等待与采购）** | **约 26-64 人日**（区间较宽，取决于法务/硬件/运维依赖与是否需额外性能/渗透测试） | 外部审批 1-3 月+ | — |

> 不确定性：外部备案/测评周期、企业主体注册进度、学校配合程度、板卡到货时间、法务对 AI 标识/ToC 口径/AI 备案的最终要求、生产环境重建复杂度、是否需要线上支付/第三方渗透测试均会影响总量与排期。

## 五、本轮已提交记录（本地提交，未推送/部署/发布）

| 提交 | 文档 | 内容 | 验证 |
|------|------|------|------|
| `105d9a09` / `496b635d` | DOC-143 / TOC-UP-015 | 档案编辑清空可选字段持久化修复（前端显式 null + 后端 `updateProfileFields` 显式 SET） | 后端 2633 tests、parent-h5 261 tests、tsc/lint/build 全绿（隔离副本红→绿） |
| `a1bb686b` / `b8788017` | DOC-144 / TOC-UP-016 | 档案页保存/删除在途锁与禁用、删除编辑中档案重置编辑态、列表请求序号 | parent-h5 264 tests + tsc/lint/build 全绿（隔离副本红→绿） |
| `8c59d74f` / 本次 docs | DOC-148 / TOC-UP-017 | 设备页解绑在途锁/解绑中状态/清旧错误、设备列表请求序号 | parent-h5 266 tests + tsc/lint/build 全绿（隔离副本红→绿） |
| `570818a9` / `750143e6` | DOC-145 / TEST-ISO-001 | 4 个 shell 单测固定 `/tmp` 写入改 mktemp+trap | 17/17 shell 套件原样通过，固定 `/tmp` 路径 ABSENT |
| `b5cfcc45` / `8f2230d4` | DOC-146 / COMP-AUDIT-001 | 删除权定时清理任务核对 + AI 生成内容标识现状核对；更正过时注释/审计文案 | 后端 2633 tests 通过；design/07 §5/§9 核对记录更新 |
| 本报告 | DOC-147 / COMM-READY-001 | 商用准备全项目评估/基线/计划 | 见 §二、§三 |
| `e52971ef` / 本次 docs | DOC-160 / TOC-UP-025 | 设备偏好并发首次保存唯一约束冲突回查并转显式 SET 更新 | 定向 10 + 后端全量 2639 tests（隔离红→绿） |
| `66c344e6` / 本次 docs | DOC-161 / TOC-UP-026 | 档案更新年龄精确整数校验（拒绝小数截断/整数回绕） | 定向 11 + 后端全量 2639 tests（隔离红→绿） |
| `d360d707` / 本次 docs | DOC-162 + DOC-166 / TOC-UP-027/031 | 恢复出厂显式清空 server_url + 设备解绑/恢复出厂/家庭解绑事务原子性 | 定向 33 + 后端全量 2639 tests（隔离红→绿） |
| `e5587e90` / 本次 docs | DOC-163 / TOC-UP-028 | 验证码发送 Redis setIfAbsent 原子冷却键与失败释放 | 定向 17 + 后端全量 2639 tests（隔离红→绿） |
| `0e4c7639` / 本次 docs | DOC-164 + DOC-165 / TOC-UP-029/030 | 成长观察缺少 profileId 旧请求失效 + 隐私页删除后迟到清单响应防护 | parent-h5 28 文件 282 tests + tsc/lint/build/coverage 全绿（隔离红→绿） |
| `ba9df33c` / 本次 docs | DOC-167 / TOC-UP-032 | 隐私删除解绑 noRollbackFor（避免跳过失败设备触发 rollback-only） | 定向 65 + 后端全量 2643 tests（隔离红→绿） |
| `498a475e` / 本次 docs | DOC-168 / TOC-UP-033 | 验证码校验 Redis Lua compare-and-delete 原子消费 | 定向 65 + 后端全量 2643 tests（隔离红→绿） |
| `94b6e6a4` / 本次 docs | DOC-169 / TOC-UP-034 | 档案更新并发删除 0 行守卫 | 定向 65 + 后端全量 2643 tests（隔离红→绿） |
| `65e9ccde` / 本次 docs | DOC-170 + DOC-171 / TOC-UP-035/036 | 档案删除在途切换编辑/设备解绑在途切换偏好不误清理 | 定向 74 + parent-h5 28 文件 285 tests + tsc/lint/build/coverage 全绿（隔离红→绿） |
| `f3a37b6b` / 本次 docs | DOC-172 / TOC-UP-037 | 绑定验证码生成失败展示重试按钮 | 定向 74 + parent-h5 28 文件 285 tests + tsc/lint/build/coverage 全绿（隔离红→绿） |
| `645eef1f` / 本次 docs | DOC-173 / TOC-INT-001 | 新增 `TocPostgresIntegrationIT`：隔离 PG15 + 真实 Spring 事务代理验证 5 例（含 noRollbackFor 对照回退红） | 集成 IT 5/5 passed；后端单测 2643 tests（隔离离线） |
| `e156836a` / 本次 docs | DOC-174 / TOC-UP-038 | `report/online` 信任边界（SN↔deviceCode 派生一致/已登记 SN 一致/SN≤32） | 定向 31 + 后端全量 2646 tests；生产 UAT PASS=64 含负向检查 |
| `0f09e8ee` / 本次 docs | DOC-175 / TOC-UP-039 | 四端 AI 生成内容显式标识（学生聊天/家长成长观察/教师摘要与档案） | student 78/978、parent 28/285、teacher 35/221；四端生产构建部署 |
| 本次 docs | DOC-176~177 / OPS-REL-001、COMP-DELIV-001 | 生产部署/安全头/加密启用/换新库/SSH 加固/合规草案交付 | UAT 64/64；Flyway 50；加密回填 45 后清库；`compliance/` 10 份草案/清单 |

工作区起始干净（`9e509245`），本轮所有变更已本地提交；无推送、无部署、无发布、未改 `.env`/CI 配置、未触碰生产/真实数据。

## 六、当前阻塞清单（需用户/外部处理，本轮未绕过）

1. **企业主体/合规行政**：企业主体注册；COMP-001 等保二级、COMP-002 算法备案、COMP-003 教育 App 备案、COMP-004 告知同意与 ToC 口径法务审定、COMP-007 年度合规审计（红线 #7）；AI 生成内容标识文案/位置/元数据方案决策；数据留存口径确认（非撤回用户情绪日记等、未完成超期会话、≤15 工作日人工响应 SOP）。
2. **凭据与外部服务**：阿里云短信凭证/签名/专用预警模板（BIZ-003）；企微 OAuth 凭据（BIZ-002）；告警企微应用凭证（OPS-MON-004/frozen/88）；生产环境全部密钥/访问凭据（生产重建）。
3. **生产环境与发布审批**：生产已下线清理，需负责人审批复建、回补访问公钥/密钥、`BACKUP_VOLUME` 设置与旧卷处理、cron/远程备份、恢复演练、安全组/WAF/主机加固记录；发布需审批（红线 #4/#6）。
4. **加密启用决策**：`ENCRYPTION_ENABLED=false`（历史 UAT）是否/何时开启及密钥治理/迁移回滚（COMP-008，红线 #2/#3）。
5. **硬件**：ESP32-S3 板卡缺失导致 HW-008/009/012/013 与 E2E-01~13 无法执行；`report/online` 首次注册信任边界协议需审批；固件显式 mode UI/IPC 规格待定。
6. **环境限制（本轮未能验证的本地项）**：Docker daemon 不可用（无法本地跑 Docker Build Smoke / 真实 PostgreSQL 清理演练）；本地 `venv-voice` 缺 `dashscope`/`edge-tts`（tts-service 9 failed，未安装）；无真实浏览器/真机 E2E；CI/远程 UAT 结果引用历史记录未重跑。
7. **范围待确认**：若 toC 商用需要线上支付/订阅计费，需确认范围与方案（当前仓库仅见租户套餐/权益校验，无支付渠道实现）。

## 七、建议下一步（按顺序）

1. **负责人/法务**：确认企业主体与合规启动排期（等保/算法备案/App 备案/法务审定）；对 AI 生成标识、ToC 告知/预警/非诊断口径、数据留存口径给出书面决策（红线 #7）。
2. **负责人/运维**：批准生产复建方案与密钥回补；处理 `deploy_dbbackups` 遗留卷（设置 `BACKUP_VOLUME=mindsafe_dbbackups`）；确定云安全组/WAF/主机加固与备份恢复演练安排；提供短信/企微/告警凭据并确认 COMP-008 加密启用决策。
3. **硬件**：提供 ESP32-S3 板卡并安排真机联调；审批 `report/online` 信任边界修复方案与固件 mode 规格。
4. **工程（可并行，待授权后）**：在 CI/隔离 PostgreSQL 环境执行真实清理演练与全量 CI（含 Docker Build Smoke/Python/IT）；如需推送触发 CI 请负责人批准（本轮不推）；继续在本地清理剩余非阻塞缺陷（如 toC `toc-assessment` 请求竞态等）并保持 `mvn`/四端测试/17 shell 套件回归。
5. 上述外部条件满足后，按 `DEPLOY-GUIDE.md` 复建部署并执行生产后置冒烟、E2E、备份恢复演练与发布审批；在发布审批通过前**不得对外宣称已具备正式商用上线条件**。

---

_本报告为技术准备度评估与计划，不构成合规/法律意见或发布批准；所有外部责任事项与监管判断由负责人/法务决策。_
