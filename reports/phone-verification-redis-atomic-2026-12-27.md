# toB 手机验证码服务并发原子性加固与真实 Redis 复核（2026-12-27，DOC-191 / TOC-049）

> 任务来源：负责人「继续推进商用准备中可在本地完成的事项」（P1-5 持续本地代码审查修复）。补齐此前 `reports/toc-auth-rate-limit-atomic-2026-12-27.md` 明确登记「未修改 toB `PhoneVerificationService`」的同类并发缺口。
> 范围：`backend/counseling-service/src/main/java/com/mindsafe/service/sms/PhoneVerificationService.java`、`PhoneVerificationServiceTest.java`；新增 `backend/counseling-app/src/test/java/com/mindsafe/PhoneVerificationRedisIT.java`；**无 schema/API 路径变更**；修复阶段未推送/部署/发布（2026-12-27 负责人批准后已推送 `origin/main` 并部署生产 + 生产并发定向验证通过，见 DOC-192 `reports/production-deploy-sms-atomic-2026-12-27.md`）。

## 一、缺陷与证据（修复前）

`PhoneVerificationService` 被家长端「手机验证码绑定」（`ParentController.send-code/verify-phone`）与「监护人同意」（`GuardianConsentService.requestConsent/confirmConsent`）使用。

1. **发送验证码冷却非原子（可并发重复发短信）**：修复前 `sendCode` 用 `redisTemplate.hasKey(cooldownKey)` 判断冷却、**发送短信成功后才写冷却键**（P2-3 为消除发送失败占冷却窗口而改）。并发请求可同时通过 `hasKey=false` 检查 → 触发两次短信发送，且后写验证码覆盖前者（与 ToC TOC-UP-028 修复前同类）。
2. **验证码校验非原子（可并发重放）**：修复前 `verifyCode` 成功路径是 `get(codeKey)` → 字符串比较 → `redisTemplate.delete(codeKey)`；两个并发请求可同时读到验证码并都返回 `true`（一次性消费被并发重放）；无条件 delete 也可能误删并发新码（与 ToC TOC-UP-033 修复前同类）。
3. **红测证据（单元）**：`PhoneVerificationServiceTest` 新增 5 例后运行 **9 tests / 3 failures + 2 errors**：
   - `sendCode_concurrentReservationRejected`：未调用 `setIfAbsent`，返回错误码 `20000`（短信失败）而非预期 `10002`；
   - `sendCode_reservesCooldownBeforeSend` / `sendCode_smsFailure_releasesReservedCooldown`：`Wanted but not invoked: valueOps.setIfAbsent(...)` / 未释放冷却键；
   - `verifyCode_success_consumesAtomically` / `verifyCode_alreadyConsumed_returnsFalse`：未调用 Lua `execute`（PotentialStubbingProblem / 已消费场景仍返回 true）。

## 二、修复内容

1. **发送前 `setIfAbsent` 原子抢占 60s 冷却键**（同 TOC-UP-028 方案）：
   - `redisTemplate.opsForValue().setIfAbsent(cooldownKey, "1", 60, SECONDS)`；返回 `false` → 抛 `BizException(PARAM_INVALID, "发送过于频繁，请 60 秒后重试")`，不再触达短信；
   - 短信发送返回 false / 抛出异常 / 写入验证码异常时调用 `releaseCooldown` 删除冷却键（保留 P2-3「失败不占冷却键」语义）；
   - 成功后写 `sms:code:{phone}`（5 分钟 TTL）并删除 `sms:attempt:{phone}`。
2. **验证码校验改用 Redis Lua compare-and-delete 原子消费**（同 TOC-UP-033）：`CONSUME_CODE_SCRIPT`（值与期望一致才 DEL）返回 1 才视为通过并删除 `sms:attempt:{phone}`；返回 0/null 视为已被并发消费/已失效，返回 false。
3. 保持 `sms:code:/sms:cooldown:/sms:attempt:` 键名、TTL 与错误文案语义不变；无 API/schema 变更。

## 三、测试与证据

### 3.1 单元测试（隔离副本，离线 `mvn -o`）

- 红：`PhoneVerificationServiceTest` **9 tests / 3 failures + 2 errors**（见 §一.3）；
- 绿：修复后 **9/9 passed**（新增 5 例：并发抢占拒绝/抢占后发送顺序/发送失败释放冷却/成功后 Lua 消费/已消费返回 false；更新既有 3 例以对齐新时序与原子抢占契约）；
- 后端全量单测：**2669 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 530 / service 1406 / api 603 / app 12；service 较上轮 +5）。

### 3.2 真实 Redis 7 集成测试 `PhoneVerificationRedisIT`

`backend/counseling-app/src/test/java/com/mindsafe/PhoneVerificationRedisIT.java`（`*IT`，CI `mvn verify`/failsafe 自动执行；真实 `StringRedisTemplate` + 真实 `PhoneVerificationService`，仅 mock `SmsService`）：

| 用例 | 真实 Redis 断言 |
|---|---|
| `sendCodeConcurrentOnlyOneSmsOnRealRedis` | 两线程并发发送验证码：**恰好 1 成功 / 1 被 60s 冷却拒绝**，短信服务仅调用 **1 次**，`sms:code`/`sms:cooldown` 存在且冷却 TTL 1-60s（SETNX 原子抢占生效） |
| `sendCodeFailureReleasesCooldownAndRetryWorksOnRealRedis` | 短信失败 → 冷却键/验证码键均不存在；随后重试成功（短信 1 次、验证码 6 位、冷却 TTL 生效）；立即二次发送被「60 秒」拒绝且不再发短信（失败不占冷却语义保留） |
| `verifyCodeConcurrentReplayOnlyOnceOnRealRedis` | 两线程并发校验同一验证码：**恰好 1 true / 1 false**；之后 `sms:code` 与 `sms:attempt` 键均被删除（Lua compare-and-delete 原子消费，无并发重放） |

- 运行环境：隔离 PG 15.17（随机端口 53041，48/50 迁移跳过需 pgvector 的 V24/V30）+ 远程服务器既有 `redis:7-alpine` 镜像启动**临时隔离容器**（唯一名称 `mindsafe-it-redis-sms-0bec67`，仅绑定服务器 `127.0.0.1` 随机端口 32769，无持久卷、无业务数据；未拉取镜像）+ 临时 SSH 隧道（本地 53100，`PING→PONG` 验证）。
- 结果：`PhoneVerificationRedisIT` **3/3 passed**；与 `GuardianConsentFlowIT`（HTTP+真实 Redis/PG 监护人同意闭环）同批 **9/9 passed**（确认既有流程不受影响）。
- 清理：SSH 隧道已 exit（本地端口无监听）、远程临时容器已 `docker rm -f`（残留计数 **0**）、副本 PG 已停止（`pg_isready` 无响应）、隔离副本 `/private/tmp/mindsafe-sms-WRrKlJ` 删除确认 **ABSENT**；生产 `mindsafe-*` 容器健康状态未受影响；原树 `backend/*/target` 未触碰。

## 四、限制

- 本机无 Redis，真实 Redis 验证沿用远程服务器临时隔离容器 + SSH 隧道（仅监听 127.0.0.1 随机端口、用后即删）；未触碰生产 Redis 实例/数据。
- 验证码失败次数计数 `sms:attempt:{phone}` 仍为 `get` + `set` 非原子（5 次废码/5 分钟 TTL 语义不变，本轮未改）；短信通道仍为 `SMS_PROVIDER=logging`（真实短信凭据/模板外部阻塞不变）。
- 未做更高并发压力/故障注入（如 Redis 不可用/超时降级）；`GuardianConsentFlowIT` 与 `PhoneVerificationRedisIT` 将在推送后由 CI 自动复核。

## 五、变更文件

| 文件 | 变更 |
|---|---|
| `backend/counseling-service/src/main/java/com/mindsafe/service/sms/PhoneVerificationService.java` | `sendCode` 改用 `setIfAbsent` 原子冷却抢占 + 失败/异常释放；`verifyCode` 成功路径改用 Lua compare-and-delete 原子消费 |
| `backend/counseling-service/src/test/java/com/mindsafe/service/sms/PhoneVerificationServiceTest.java` | 更新 3 个既有用例时序/抢占契约；新增 5 例回归（红→绿） |
| `backend/counseling-app/src/test/java/com/mindsafe/PhoneVerificationRedisIT.java` | 新增真实 Redis 集成测试 3 例 |
| `reports/phone-verification-redis-atomic-2026-12-27.md` | 本报告 |
| `CHANGELOG.md`、`design/BEACON.md`、`design/TASK-TRACKER.md`、`design/05_系统测试指导.md`、`reports/commercial-readiness-2026-12-26.md`、`reports/toc-commercial-release-push-2026-12-26.md` | 同步 TOC-049 / DOC-191 记录 |
