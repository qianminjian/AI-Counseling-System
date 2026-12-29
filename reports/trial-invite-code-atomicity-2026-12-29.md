# 试用邀请码并发消费原子性修复（2026-12-29，TOC-052 / DOC-197）

> 任务来源：负责人「继续推进商用准备中可在本地完成的事项」（2026-12-29）。
> 范围：加固 `/api/v1/auth/trial/register` 试用邀请码消费；无数据库 schema/Flyway 迁移、无 API 响应形状变更、无配置/密钥变更；未推送、未部署；本记录不含任何密钥或真实个人信息。

## 一、缺陷与证据

- `TrialAuthService.doRegisterTrialUser` 原流程：`validateAndConsumeInviteCode` 用 `selectOne ... LIMIT 1` 读取邀请码并做应用层校验（`isUsable()` + `usedCount >= maxUses`；其中后者因 `isUsable()` 已先对用尽返回 false 而实际不可达），随后创建用户与同意记录，最后用 `updateById(usedCount = 读值 + 1, boundUserId ...)` 回写。校验与消费是两条独立 SQL、中间还夹着多表写入，**非原子**。
- 并发影响：
  - 单次码（`max_uses=1`）：多个并发注册可同时通过校验并各自创建 `trial_student` 用户（单次邀请码被多人使用，超发试用账号）。
  - 共享码（`max_uses=N`）：并发请求可超上限注册，且 `used_count` 因「读值 + 1」丢失更新停留在较小值（后续仍可继续注册）。
- **红测证据**（隔离 PostgreSQL 15 + Spring 事务代理，`TrialInviteCodeAtomicityIT` 对旧实现实跑，2 failures）：
  - 单次码 8 线程并发（3 轮，第 1 轮即失败）：`[round 0 成功注册用户数] Expected size: 1 but was: 5`；
  - 共享码 `max_uses=3` 12 线程并发：`expected: 3L but was: 12L`（12 个请求全部注册成功）。

## 二、修复内容

- `TrialInviteCodeMapper.consumeOne`（新增 `@Update` 原子条件消费，返回影响行数）：
  ```sql
  UPDATE tenant_template.trial_invite_codes
     SET used_count = COALESCE(used_count, 0) + 1,
         used_at = #{usedAt},
         bound_user_id = CASE WHEN max_uses = 1 THEN #{userId} ELSE bound_user_id END
   WHERE tenant_id = #{tenantId}
     AND code = #{code}
     AND status = 'active'
     AND (expires_at IS NULL OR expires_at > #{usedAt})
     AND bound_user_id IS NULL
     AND (used_count IS NULL OR max_uses IS NULL OR used_count < max_uses)
  ```
  并发请求由数据库行锁串行化（READ COMMITTED 下后到语句在锁释放后重评 WHERE）：仅满足条件的请求影响 1 行，其余返回 0。
- `TrialAuthService.doRegisterTrialUser`：
  - 先 `validateInviteCode`（区分无效 20004 / 已用尽 20005，修复用尽分支被 `isUsable()` 遮蔽的不可达问题）；
  - 预生成 `userId` 并调用 `consumeOne(TRIAL_TENANT_ID, inviteCode, userId, now)`；返回 0 时抛 `INVITE_CODE_EXHAUSTED` 且不创建用户/同意记录；
  - 移除注册尾部 `updateById` 读值+1 回写；消费与用户/同意插入位于同一 `@Transactional`，后续任一步失败整体回滚（消费随之回滚）。
- `TrialAuthServiceTest`：更新注册成功用例为原子消费契约（捕获消费传入的 `userId`、断言 `updateById` 不再调用），新增 `consumeRaceLostRejected`（消费返回 0 → 拒绝且不建用户/同意）、用尽用例断言 `INVITE_CODE_EXHAUSTED`（共 17 tests）。

## 三、验证结果

- 红：`TrialInviteCodeAtomicityIT` **2 failures**（单次码 1 vs 5；共享码 3 vs 12）。
- 定向绿：`TrialAuthServiceTest` **17/17**。
- 后端全量单测（隔离副本离线 `mvn -o test`）：**2681 tests，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 531 / service 1416 / api 604 / app 12；较上轮 2680 +1）。
- 真实 PostgreSQL 集成（隔离 PG 15.17，48/50 迁移跳过依赖 pgvector 的 V24/V30；真实 Redis 7 临时容器 + SSH 隧道）：
  - `TrialInviteCodeAtomicityIT` **2/2**：单次码 8 线程并发 ×3 轮，每轮恰好 1 个成功、`used_count=1`、`bound_user_id=成功者 userId`、顺序重放被拒；共享码 `max_uses=3` 12 线程并发恰好 3 个成功、`used_count=3`、`bound_user_id IS NULL`；
  - 同批回归：`AuthFlowIT` 6/6、`GuardianConsentFlowIT` 6/6、`RedisAtomicityIT` 8/8、`PhoneVerificationRedisIT` 3/3、`TocRedisIntegrationIT` 4/4 → **29/29 passed，BUILD SUCCESS**。
- 隔离与清理：隔离目录 `/private/tmp/mindsafe-invite-atomic-jYcEyC` 内 rsync 拷贝 `backend/`+`data/`（无符号链接）+ APFS clone `~/.m2/repository`；`HOME`/`TMPDIR`/`-Dmaven.repo.local`/`-Djava.io.tmpdir`/`-Duser.home` 全部重定向；临时 Redis 容器已删除（`RESIDUAL=0`）、SSH 隧道退出、隔离 PG 已停止、端口 62517/62518 CLOSED、隔离目录已删除 ABSENT；生产 5 个 `mindsafe-*` 容器未触碰（仍 healthy）；原树 `backend/*/target` mtime 仍为 2026-12-20 22:35:50 未变。

## 四、限制与后续

- 本地隔离 PG 跳过 V24/V30（本机无 pgvector）；推送后 CI 将在 PostgreSQL 16 + pgvector 完整 50 迁移下复跑全部 failsafe IT。
- 本次仅本地提交，**未推送、未部署**；生产部署需负责人另行批准。
- 邀请码失效/用尽错误码语义修正：共享码用尽由原实际返回 20004（因 `isUsable()` 遮蔽）改为设计意图 20005（`INVITE_CODE_EXHAUSTED`「邀请码已达使用上限」）；单次码已绑定仍返回 20004（与既有行为一致）；`AuthFlowIT` 无效邀请码 20004 断言保持通过。

## 五、变更文件

- `backend/counseling-domain/src/main/java/com/mindsafe/domain/mapper/TrialInviteCodeMapper.java`
- `backend/counseling-service/src/main/java/com/mindsafe/service/auth/TrialAuthService.java`
- `backend/counseling-service/src/test/java/com/mindsafe/service/auth/TrialAuthServiceTest.java`
- `backend/counseling-app/src/test/java/com/mindsafe/TrialInviteCodeAtomicityIT.java`（新增）
- 文档同步：本报告 + `CHANGELOG.md`、`design/BEACON.md`、`design/TASK-TRACKER.md`、`design/05_系统测试指导.md`、`reports/commercial-readiness-2026-12-26.md`、`reports/toc-commercial-release-push-2026-12-26.md`（DOC-197）
