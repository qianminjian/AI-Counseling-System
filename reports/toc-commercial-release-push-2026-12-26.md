# toC 商用发布推进报告（2026-12-26，DOC-153 / TOC-COMM-001）

> 任务来源：负责人「/doing 下专题核对/归档」后第 4 项「将 2c 的方向，全面推进商用发布的目标」。本轮在本地安全边界内继续完成 ToC 代码/测试/文档可执行项；生产发布、真实短信/加密/硬件等外部门禁未绕过。
> **2026-12-26 执行更新（DOC-159 / OPS-PROD-001）**：按负责人后续指令已执行生产环境技术复建（远程独立项目 `mindsafe` 部署最新 `2b5039f1` backend/parent-h5 healthy）、备份卷 `mindsafe_dbbackups`/cron/手动备份/隔离恢复演练（计数一致通过）、权限与外部安全核查、真实环境 UAT 复测（smoke 32/32 + 模拟器 PASS=64 FAIL=0）；回滚镜像/前端/DB 素材保留。仍阻塞：root 侧 nginx `/parent/` 安全头与全量生产路由、云安全组/WAF/SSH 加固、正式发布审批/合规/SMS/加密/硬件门禁、DB 合成测试残留清理/换新库、异地备份；详见 `reports/production-rebuild-ops-2026-12-26.md`。
> **2026-12-26 追加（DOC-154/155/156/157）**：继续推进 ToC 本地商用准备项——TOC-UP-021 后端设备偏好清空可选字段改显式 SET 允许置 null（后端全量 **2634 测试** 0 failures/2 skipped）；TOC-UP-022 parent-h5 档案年龄前端校验（`validateTocAge`）；TOC-UP-023 档案昵称≤50/兴趣≤500 前端长度校验对齐后端；TOC-UP-024 设备解绑当前展开偏好面板设备后关闭面板并失效在途偏好状态；parent-h5 **28 文件 280 测试** + tsc + lint(src) + build 全绿；四端前端合计 **1541 测试**。TOC-UP-001~024 全部完成；外部商用阻塞不变，详见 `reports/toc-preference-clear-fields-2026-12-26.md`、`reports/toc-profile-age-validation-2026-12-26.md`、`reports/toc-profile-field-limits-2026-12-26.md`、`reports/toc-unbind-pref-panel-reset-2026-12-26.md`。
> **2026-12-26 追加（DOC-160~166）**：继续推进 ToC 本地商用准备项——TOC-UP-025 设备偏好并发首次保存撞唯一约束回查转更新；TOC-UP-026 档案更新年龄精确整数校验；TOC-UP-027 恢复出厂显式清空 server_url；TOC-UP-028 验证码发送 Redis 原子冷却键；TOC-UP-031 设备解绑/恢复出厂/家庭解绑补齐 @Transactional；TOC-UP-029 成长观察缺 profileId 使旧请求失效；TOC-UP-030 隐私页删除后迟到清单响应失效；隔离 mktemp 副本红→绿，后端全量 **2639 测试** 0 failures/0 errors/0 skipped，parent-h5 **28 文件 282 测试** + tsc + lint(src) + build + 覆盖率四维度 ≥80%（92.07/85.21/86.99/94.66），四端 **1543 测试**。TOC-UP-001~031 全部完成；外部商用阻塞不变，详见 `reports/toc-preference-upsert-race-2026-12-26.md`、`reports/toc-profile-age-exact-integer-2026-12-26.md`、`reports/toc-device-factory-reset-2026-12-26.md`、`reports/toc-auth-send-code-cooldown-2026-12-26.md`、`reports/toc-assessment-missing-profile-race-2026-12-26.md`、`reports/toc-privacy-overview-late-response-2026-12-26.md`、`reports/toc-device-write-transactionality-2026-12-26.md`。
> **2026-12-27 追加（DOC-167~172）**：继续推进 ToC 本地商用准备项——TOC-UP-032 隐私删除解绑 `noRollbackFor`；TOC-UP-033 验证码 Redis Lua 原子消费；TOC-UP-034 档案更新并发删除 0 行守卫；TOC-UP-035 档案页删除在途切换编辑不误清空；TOC-UP-036 设备页解绑在途切换偏好不误关闭；TOC-UP-037 设备配置页绑定验证码生成失败可重试；隔离 mktemp 副本红→绿，后端全量 **2643 测试**（0 failures/0 errors/0 skipped），parent-h5 **28 文件 285 测试** + tsc + lint(src) + build + 覆盖率四维度 ≥80%（92.43/85.56/87.55/94.88），四端 **1546 测试**。TOC-UP-001~037 全部完成；外部商用阻塞不变，详见 `reports/toc-privacy-unbind-rollback-only-2026-12-27.md`、`reports/toc-auth-code-atomic-consume-2026-12-27.md`、`reports/toc-profile-update-concurrent-delete-2026-12-27.md`、`reports/toc-profiles-delete-edit-race-2026-12-27.md`、`reports/toc-devices-unbind-pref-race-2026-12-27.md`、`reports/toc-device-bind-code-retry-2026-12-27.md`。
> **2026-12-27 集成复核（DOC-173 / TOC-INT-001）**：新增 `TocPostgresIntegrationIT` 并在隔离本地 PostgreSQL 15.17 + Spring Boot 真实事务代理下 **5/5 通过**（恢复出厂清空 server_url、档案清空与更新 0 行、unbind 业务异常不回滚外层事务且回退 noRollbackFor 对照复现 `UnexpectedRollbackException`、隐私全量删除跨表提交、偏好显式置 null）；48/50 迁移执行成功（V24/V30 需 pgvector 跳过）；后端单测 2643 仍通过；限制：本机无 Redis（TOC-UP-033 Lua 仍仅 Mockito 单测）、无 pgvector/完整 Flyway、未推送 CI；报告 `reports/toc-postgres-integration-2026-12-27.md`。外部门禁不变。
> **2026-12-27 发布与合规实施（DOC-174~177）**：TOC-UP-038 `report/online` 信任边界、TOC-UP-039 四端 AI 生成内容标识已实现并部署；生产完成全量路由/安全头/加密启用/清库换新/SSH 低风险加固，UAT PASS=64；`compliance/` 法务与备案草案交付（待律师/负责人/机构审定）；云安全组/WAF（无云凭据）、真实短信凭证、企业主体/等保/算法/App 备案、硬件真机仍待外部，异地备份按负责人决定不做（风险接受）；详见 `reports/production-release-ops-2026-12-27.md`。
> **2026-12-27 异机加密备份（DOC-178 / OPS-BACKUP-001）**：已实施本机异机加密备份（DB dump + ENCRYPTION_*，GPG/Keychain/每日 launchd）与每月恢复演练（PASS），详见 `reports/offsite-encrypted-backup-2026-12-27.md`；密钥离线口令副本与密文离线介质待负责人补充。
> **2026-12-27 本地追加（TOC-UP-040/041 / DOC-179/180）**：观察合并乐观版本防并发丢失、偏好保存/解绑并发防残留；后端全量 2650 测试 + 本地 PG15 集成 6/6；本地提交 `7d1a63e4`/`bea8df7a` 未推送/未部署。
> **2026-12-27 本地追加（TOC-INT-002 / DOC-181）**：真实 Redis 集成复核 3/3（SETNX 冷却/失败释放/并发仅一次短信、Lua 同码并发仅一次登录成功）；临时隔离容器/隧道/PG/副本已清理；本地提交未推送。
> **2026-12-27 本地追加（TOC-UP-042/043 / DOC-182/183）**：档案页保存并发修复 + 认证限流 Lua 原子 TTL；parent-h5 287 测试、后端 2651 单测、Redis IT 4/4、PG IT 6/6；本地提交未推送。
> **2026-12-27 本地追加（TOC-UP-044/045 / DOC-184/185）**：**P0** 启用字段加密后 toC 手机号登录/重复注册失效修复（确定性密文 + 回填归一化）；登录页迟到验证码响应/改号状态清理；后端 2661 单测、PG IT 7/7、Redis IT 4/4、parent-h5 290 测试（四端 1553）；**部署前生产 toC 登录受影响**；本地提交未推送。
> **2026-12-27 本地追加（COMP-INT-001 / DOC-187）**：新增大范围合规相关真实 PG 集成验证 `DataRetentionCleanupIT` 2 例（数据保留期 180/365 清理规则、撤回学生优先清理、系统级审计异步落库、同意撤回全流程+幂等）；隔离 PG15 实跑 2/2 + 负向对照红 + 同库 Toc PG IT 9/9；后端全量单测 2661 tests 0 failures/0 errors/0 skipped；无生产代码/schema/API 变更；已推送 `567b9b53`，CI run 52099913240 success（PG16 全 50 迁移下 2/2）。
> **2026-12-27 本地追加（TOC-UP-046/047，DOC-188）**：parent-h5 校园家长端提交防重——同意管理撤回在途锁/撤回中禁用取消与切换孩子；登录注册提交在途锁（覆盖 onClick+form submit + 双击）；红 2 failed→parent-h5 28 文件 293 测试 + tsc/lint/build/coverage 全绿；四端 1556；本地提交未推送。
> **2026-12-27 本地追加（TOC-048，DOC-189）**：校园家长端注册账号接管漏洞修复（已注册手机号追加绑定校验原密码）+ 并发唯一约束转业务错误；红 3 failures/13→13/13，后端全量 2664 tests，新增 ParentAuthFlowIT（HTTP+真实 PG）1/1（负向对照红）+ 三 IT 同库 10/10；本地提交未推送。
> **2026-12-27 部署（OPS-REL-003，DOC-190）**：`90546567`/`0dc54223` 已推送并部署生产（CI 52102904477 success；backend `sha256:6850101e` healthy、parent-h5 24 文件 md5 一致；生产定向验证错密码 400/10002、原密码追加绑定 PASS，临时数据清理恢复基线）；详见 `reports/production-deploy-parent-auth-2026-12-27.md`。
> **2026-12-27 本地追加（TOC-049，DOC-191）**：toB 手机验证码服务并发原子性加固（sendCode 原子冷却抢占+失败释放；verifyCode Lua 原子消费）；红 3 failures+2 errors→9/9、后端全量 2669 tests、真实 Redis IT 3/3 + GuardianConsentFlowIT 同批 9/9；本地提交未推送。
> **2026-12-27 部署（OPS-REL-004，DOC-192）**：`940d9acd`/`7f723a5b` 已推送并部署生产（CI 52105393512 success；backend `sha256:1ea759d0` healthy；生产并发定向验证 `[200,400]` 原子冷却生效，临时数据清理恢复基线）；详见 `reports/production-deploy-sms-atomic-2026-12-27.md`。
> **2026-12-28 本地追加（TOC-050，DOC-193）**：后端 Redis 原子性收口（验证码单脚本原子校验/写入即时废码；限流/时长/登录锁定原子计数+TTL；会话记忆原子写+PEXPIRE）；红 24F+4E→75/75、后端全量 2675 tests、真实 Redis IT 7/7 + 同批 20/20；无 schema/API 变更；隔离资源已清理；本地提交未推送。
> **2026-12-28 部署（OPS-REL-005，DOC-194）**：`df617526`/`40d2793c` 已推送并部署生产（CI 52237334322 success；backend `sha256:dde88875` healthy；生产定向验证 ToC 即时废码/单次消费 + toB 并发冷却/8 线程并发错误不绕过 PASS，临时数据清理恢复基线）；详见 `reports/production-deploy-redis-atomic-2026-12-28.md`。
> **2026-12-28 本地追加（TOC-051，DOC-195）**：Refresh Token 轮换并发重放修复（`TokenBlacklistService.consumeIfActive` Redis SET NX PX 原子消费旧 jti；`AuthController.refresh` 原子消费替代两步检查/拉黑）；红 1F（expected 1 but was 2）→ 定向 8/8 + 34/34、后端全量 2680 tests、真实 Redis IT 8/8 + 同批 21/21；无 schema/API 变更；隔离资源已清理；本地提交未推送。
> **2026-12-29 部署（OPS-REL-006，DOC-196）**：`f77b52f8`/`ee2bb2f9` 已推送并部署生产（CI 52419821613 success；backend `sha256:a1cb95aa` healthy；生产定向验证 8 线程并发 refresh 同一 token 仅 1 成功 + 7 拒绝 401 code=20001、重放旧 token 401、新 token 单次轮换 200/再重放 401 PASS，临时账号清理恢复基线）；详见 `reports/production-deploy-refresh-atomic-2026-12-29.md`。
> **2026-12-29 本地追加（TOC-052，DOC-197）**：试用邀请码并发消费原子性修复（`TrialInviteCodeMapper.consumeOne` 条件 UPDATE 原子消费；`TrialAuthService` 消费失败 20005 不建用户、移除尾部 updateById；修复并发注册绕过邀请码次数上限）；红 IT 2 failures（单次码 1 vs 5、共享码 3 vs 12）→ 绿 2/2 + TrialAuthServiceTest 17/17、后端全量 2681 tests、真实 PG15 + Redis 7 同批 29/29；无 schema/API 变更；隔离资源已清理；本地提交未推送。
> **2026-12-29 部署（OPS-REL-007，DOC-198）**：`43679ace`/`63330d9a` 已推送并部署生产（CI 52443956646 success；backend `sha256:7f77684b` healthy；生产定向验证 单次码 8 并发仅 1 成功 + 共享码 max_uses=3 12 并发恰好 3 成功、重放均 400 PASS，临时合成数据清理恢复基线）；详见 `reports/production-deploy-invite-atomic-2026-12-29.md`。
> **2026-12-29 追加（TOC-053，DOC-199）**：设备绑定验证码失败计数回滚与并发绑定竞态修复——`DeviceService.bind` 改 `@Transactional(noRollbackFor = BizException.class)` 使 fail_count/locked_until 落库 + `requireDeviceForUpdate` 设备行锁（bind/unbind/factoryReset 串行化）；新增 `DeviceBindAtomicityIT` 2 例（红 2F → 绿 2/2）；后端全量 2683 tests 0 failures/0 errors/0 skipped；真实 PG15 + Redis 7 批 31/31；本地提交未推送；报告 `reports/device-bind-atomicity-2026-12-29.md`
> **2026-12-31 部署（OPS-REL-010，DOC-204）**：`49804529`/`508b87fe`（含祖先 `c23500b9`）已推送并部署生产（CI 52939489401 success；backend `sha256:d7baee75` healthy；部署后首个 30 分钟 cron 边界 10:00:00Z 无 UsageCollector/调度异常日志（部署前 48h 98 条），ERROR=1 仅 SMS-DEV-ONLY；DB 只读基线一致；回滚素材保留）
> **2026-12-29 追加（TOC-055，DOC-203）**：计量采集定时任务时间参数绑定修复——既有 `UsageCollector` 将 `java.time.Instant` 传 `JdbcTemplate.update` 致生产每 30 分钟 `PSQLException: Can't infer the SQL type to use for an instance of java.time.Instant`、`usage_events` 从未写入；改 JDBC 4.2 UTC `OffsetDateTime`；新增 `UsageCollectorPostgresIT` 2 例红 2 errors → 绿 2/2、单测 2/2、后端全量 2686 tests、真实 PG15 同批 21/21；本地提交未推送；活跃学生快照口径差异待决策；报告 `reports/usage-collector-instant-binding-2026-12-29.md`
> **2026-12-29 部署（OPS-REL-009，DOC-202）**：`93c8a039`/`92e8e6f7` 已推送并部署生产（CI 52490619302 success；backend `sha256:33f947ee` healthy；生产定向验证 5 设备×6 并发首次上线每台 1×200+5×401 单行 ONLINE_UNBOUND、已绑定 bind-code 400、Race A 5 轮 ONLINE_UNBOUND/ACTIVE=0、Race B 5 轮 ONLINE_BOUND/ACTIVE=1 PASS，临时合成账号/设备清理恢复基线；巡检发现既有 UsageCollector 定时任务 Instant 绑定失败，另立 TOC-055/DOC-203）
> **2026-12-29 追加（TOC-054，DOC-201）**：设备在线状态回写与绑定态变更并发原子性修复——`reportOnline`/`createBindCode` 加 `@Transactional` + 设备行锁（`findDeviceForUpdate`/`requireDeviceForUpdate`），首次注册改 `insertIfAbsent`（`ON CONFLICT DO NOTHING` 冲突后锁定重读）；新增 `DeviceStateAtomicityIT` 5 例（红 5F → 绿 5/5）；后端全量 2686 tests 0 failures/0 errors/0 skipped；真实 PG15 同批 19/19；本地提交未推送；报告 `reports/device-online-state-atomicity-2026-12-29.md`
> **2026-12-29 部署（OPS-REL-008，DOC-200）**：`247c016c`/`422a81a5` 已推送并部署生产（CI 52469404200 success；backend `sha256:57326ae4` healthy；生产定向验证 3 次错误码 fail_count=3 锁定 + 双未使用验证码 3 轮并发绑定每轮 1 成功/1 拒绝 PASS，临时合成账号/设备清理恢复基线）

## 一、本轮 ToC 推进结果

### 1.1 doing 专题归档
- `doing/102` toC 儿童陪伴聊天助手升级专题（Phase A/B + TOC-UP-007~017）技术范围已完成，已按 `design-document-management` 规则合并最终态到主文档 01/02/03/05/06/07/08/09/10/12/13/15 并归档 `design/his/102_toC儿童陪伴聊天助手_升级方案与SPEC.md`（DOC-149）。`doing/100/101` 硬件专题因无 ESP32-S3 板卡/审批阻塞保留不动并报告（见 `reports/doing-cleanup-2026-12-26.md`）。

### 1.2 新增 ToC 本地修复（先红后绿）
| 编号/文档 | 提交 | 内容 | 结果 |
|-----------|------|------|------|
| TOC-UP-018 / DOC-150 | `a1f28312` + 本次 docs | 隐私控制页删除在途同步锁防重复不可逆删除请求；删除中禁用取消/确认按钮 | 红 1 failed/55 passed → 定向 56 passed；全量纳入 269 |
| TOC-UP-019 / DOC-151 | `69c1ebdc` + 本次 docs | 成长观察页加载请求序号防切换孩子/卸载后迟到响应覆盖新孩子数据、旧加载态/周报失败状态 | 红 1 failed/5 passed → 定向 6 passed；全量纳入 269 |
| TOC-UP-020 / DOC-152 | `795008a2` + 本次 docs | 设备绑定提交在途锁/按钮禁用防重复请求（toC+校园）；验证码生成 effect 取消保护/旧码清理/清旧错误 | 红 1 failed/10 passed → 定向 11 passed；全量纳入 269 |
| TOC-UP-025 / DOC-160 | `e52971ef` + 本次 docs | `DevicePreferenceService` 并发首次保存撞 `uk_device_prefs_family` 回查并发行并转显式 SET 更新 | 红 1 error → 定向 10 passed；后端全量 2639 |
| TOC-UP-026 / DOC-161 | `66c344e6` + 本次 docs | `TocFamilyService.parseAge` 拒绝小数截断与整数溢出回绕，保持 1-18 范围 | 红 1 failure → 定向 11 passed；后端全量 2639 |
| TOC-UP-027 / DOC-162 | `d360d707` + 本次 docs | `DeviceMapper.resetFactoryState` 显式 SET `server_url=NULL`，修复恢复出厂清空失效 | 红 1 failure → 定向 27 passed；后端全量 2639 |
| TOC-UP-028 / DOC-163 | `e5587e90` + 本次 docs | `TocAuthService.sendCode` 使用 Redis `setIfAbsent` 原子冷却键，失败/异常释放并记录日志 | 红 3 failures → 定向 17 passed；后端全量 2639 |
| TOC-UP-029 / DOC-164 | `0e4c7639` + 本次 docs | `toc-assessment` 缺少 profileId 分支递增请求序号使在途旧请求失效 | 红 1 failed → 定向 67 + parent-h5 282 passed |
| TOC-UP-030 / DOC-165 | `0e4c7639` + 本次 docs | `toc-privacy` 删除成功后置 `deletedRef` 并递增序号忽略迟到/卸载后清单响应 | 红 1 failed → 定向 67 + parent-h5 282 passed |
| TOC-UP-031 / DOC-166 | `d360d707` + 本次 docs | `DeviceService.unbind/factoryReset` 与 `TocDeviceService.unbind` 补齐 `@Transactional` 多写原子性 | 红 2 failures → 定向 33 passed；后端全量 2639 |
| TOC-UP-032 / DOC-167 | `ba9df33c` + 本次 docs | `DeviceService.unbind`/`TocDeviceService.unbind` 对 `BizException` 配置 `noRollbackFor`，隐私删除跳过失败设备不触发 rollback-only | 红 2 failures → 定向 65 + 后端全量 2643 passed |
| TOC-UP-033 / DOC-168 | `498a475e` + 本次 docs | 验证码校验 Redis Lua compare-and-delete 原子消费防并发重放/误删新码 | 红 1 failure → 定向 65 + 后端全量 2643 passed |
| TOC-UP-034 / DOC-169 | `94b6e6a4` + 本次 docs | 档案更新并发删除影响 0 行抛 RESOURCE_NOT_FOUND 并跳过影子身份重建 | 红 1 failure → 定向 65 + 后端全量 2643 passed |
| TOC-UP-035 / DOC-170 | `65e9ccde` + 本次 docs | `toc-profiles` 删除在途切换编辑其他档案不误清空新编辑态（`editingIdRef`） | 红 1 failed → 定向 74 + parent-h5 285 passed |
| TOC-UP-036 / DOC-171 | `65e9ccde` + 本次 docs | `toc-devices` 解绑在途切换其他设备偏好不误关闭新面板（`prefOpenRef`） | 红 1 failed → 定向 74 + parent-h5 285 passed |
| TOC-UP-037 / DOC-172 | `f3a37b6b` + 本次 docs | 设备配置页绑定验证码生成失败展示「重新生成验证码」重试 | 红 1 failed → 定向 74 + parent-h5 285 passed |
| TOC-INT-001 / DOC-173 | `645eef1f` + 本次 docs | 新增 `TocPostgresIntegrationIT` 真实 PG15 + Spring 事务代理复核 5 例 | 隔离 IT 5/5 passed；回退对照 1 error UnexpectedRollbackException；后端单测 2643 passed |
| TOC-UP-038 / DOC-174 | `e156836a` + 本次 docs | `report/online` 信任边界（SN 派生/登记一致/长度校验） | 定向 31 + 后端 2646；生产 UAT PASS=64 |
| TOC-UP-039 / DOC-175 | `0f09e8ee` + 本次 docs | 四端 AI 生成内容显式标识 | student 978/parent 285/teacher 221；四端部署 |
| OPS-REL-001 / COMP-DELIV-001 / DOC-176~177 | 本次 docs | 生产部署/安全头/加密/清库/SSH/合规草案交付 | UAT 64/64；Flyway 50；加密回填45→清库；`compliance/` |

- 三项修复后隔离副本最终验证：parent-h5 **28 文件 / 269 测试通过** + `tsc --noEmit` 0 + `oxlint src` 0（仅既有 warning）+ `taro build --type h5` 退出 0（1 既有体积 warning）；隔离目录 `/private/tmp/mindsafe-toc-drive-fIaQgk` 已复核并清理（ABSENT）。
- 本轮最终隔离验证（DOC-160~166 后）：后端 **2639 tests 0 failures/0 errors/0 skipped（BUILD SUCCESS）**（common 46 / domain 72 / ai 530 / service 1376 / api 603 / app 12）、parent-h5 **28 文件 282 测试** + `tsc --noEmit` + `oxlint src` + `taro build --type h5` 全绿（覆盖率 Statements 92.07% / Branches 85.21% / Functions 86.99% / Lines 94.66%，四维度 ≥80%）；四端前端合计 **1543 测试**（admin 64 / parent-h5 282 / student 976 / teacher 221）；17/17 shell 套件、voice-service 56 passed/1 skipped、固件宿主 63 checks 与远程 UAT PASS=64 FAIL=0 为历史记录本轮未重跑；OpenAPI 快照 192 paths/139 schemas（未变更 API 形状）。
- 2026-12-27 本批（DOC-167~172）最终隔离验证：后端 **2643 tests 0 failures/0 errors/0 skipped（BUILD SUCCESS）**（common 46 / domain 72 / ai 530 / service 1380 / api 603 / app 12）、parent-h5 **28 文件 285 测试** + `tsc --noEmit` + `oxlint src`（2 条既有 warning）+ `taro build --type h5`（1 条既有体积 warning）全绿（覆盖率 Statements 92.43% / Branches 85.56% / Functions 87.55% / Lines 94.88%，四维度 ≥80%）；四端前端合计 **1546 测试**（admin 64 / parent-h5 285 / student 976 / teacher 221）；17 shell 套件、voice-service、固件宿主与远程 UAT PASS=64 为历史记录本轮未重跑。

### 1.3 ToC 功能/测试完成度
- TOC-UP-001~037 全部已完成（TASK-TRACKER §三十九）；TOC-UP-007 发布就绪加固 12 类问题已修复；ToC 成长观察/周报/趋势、家长预警、隐私擦除、设备绑定/偏好、登录/档案/隐私/设备页并发与竞态均已闭环；`design/doing` 中与 ToC 业务逻辑相关的专题均已归档。
- 结论：**本地可安全实现的 ToC 代码/测试/文档工作已推进到位；正式商用发布仍受以下外部门禁约束，不能宣称已可上线。**

## 二、ToC 商用发布剩余阻塞（需负责人/外部，未绕过）

| 阻塞项 | 现状/证据 | 验收/解锁条件 |
|--------|-----------|----------------|
| 真实短信通道（阿里云短信签名/模板/凭证） | `design/frozen/60/61`、`design/06`；远程 UAT 历史 `SMS_PROVIDER=logging`（回显验证码）、`MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE` 为空；真实预警/验证码未发送 | 负责人提供阿里云凭证/签名/专用预警模板（变量 `level`）并完成法务文案复核；切 `SMS_PROVIDER=aliyun`、关闭 `MINDSAFE_SMS_LOGGING_ECHO_CODE`，验证真实验证码与 ORANGE/RED 预警短信、失败降级 |
| 法务复核（告知同意/家长预警/非诊断/AI 生成内容标识） | `design/07` §4.3/§9、`design/his/102` §2.3、`reports/compliance-retention-and-ai-label-audit-2026-12-26.md`；红线 #7 未作判断 | 法务出具意见书并定稿 ToC 告知/预警/对外口径与 AI 生成标识方案（聊天页/固件/教师端），随后按定稿落地 UI/固件/文档 |
| 字段加密启用决策 | 远程 UAT 历史 `ENCRYPTION_ENABLED=false`；COMP-008 代码/密钥脚本就绪（V49/回填/`scripts/gen-encryption-key.sh`） | 负责人决策是否/何时启用、密钥治理与回滚演练（红线 #2/#3） |
| 企业主体/备案（等保二级/算法备案/教育 App 备案/年度审计） | `design/frozen/60`（COMP-001/002/003/007）；企业主体注册为起点，外部周期 1-3 月/30-60 工作日 | 负责人/法务推进企业主体与备案材料；不阻塞本地代码但阻塞正式对外商用 |
| 硬件终端真机与信任边界 | `design/doing/100/101`；无 ESP32-S3 板卡，HW-008/009/012/013 与 E2E-01~13 未执行；`report/online` 首次免 token 注册信任边界待审批；固件显式 mode UI/IPC 规格待定 | 提供板卡与联调环境完成真机 E2E；负责人审批信任边界/协议修复；产品补 mode 规格 |
| 生产环境复建/发布审批/密钥、备份恢复演练与安全加固 | 生产自 2026-11-03/04 下线清理（`design/04` §5.4、`DEPLOY-GUIDE`）；遗留卷 `deploy_dbbackups` 冲突、cron 未装/远程备份未配、无恢复演练记录；CI/UAT 历史记录未在本轮复跑 | 负责人批准生产复建与密钥回补（红线 #4/#6）；设置 `BACKUP_VOLUME=mindsafe_dbbackups`、cron/远程备份、季度恢复演练记录、安全组/WAF/主机加固、生产复建后冒烟与真实环境 UAT 复测 |
| 运营准备 | 客户/学校开通培训、客服话术、异常处置 SOP、知识库内容审核/运营、家长沟通材料 | 业务/运营负责人准备并演练；依赖法务口径定稿 |

## 三、建议下一步（按优先级）

1. **负责人/法务**：确认 ToC 告知同意/预警/非诊断与 AI 生成标识口径（红线 #7），启动企业主体/等保/算法备案/App 备案；决定 COMP-008 加密是否启用。
2. **负责人/外部**：提供阿里云短信签名/模板/凭证；批准生产复建与密钥回补、备份卷处理与恢复演练；提供 ESP32-S3 板卡并审批 `report/online` 信任边界方案。
3. **工程（在外部门禁解锁后）**：真实短信/加密/硬件联调；生产复建后执行 CI 门禁、部署冒烟、真实环境 UAT 复测与备份恢复演练；`9e509245` 之后本轮所有本地提交仍待负责人批准后推送触发 CI（本轮不推送）。
4. 在上述外部门禁满足前，ToC 本地可安全完成的功能/测试/文档项已按本轮范围推进完毕；后续如需继续本地深挖，可在不突破隔离/不触碰生产/不安装依赖边界下开展更多审查，但不应据此宣称正式商用就绪。

## 四、限制与说明

- 本轮未访问远程 UAT/生产、未重跑 CI/远程模拟器、未安装依赖、未推送/部署/发布；UAT PASS=64、CI run 50627655671 等仅引用历史记录。
- 未执行真实的 PostgreSQL 集成/浏览器 E2E/硬件真机测试；测试为隔离副本 mock/jsdom + 构建 + 静态检查。
- 本报告为工程推进状态，不构成合规/法律意见或发布批准。
