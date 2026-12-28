# 后端 Redis 原子性收口与验证码校验原子化（2026-12-28，DOC-193 / TOC-050）

> 任务来源：负责人「继续推进商用准备中可在本地完成的事项」（P1-5 持续本地代码审查修复）。补齐 `reports/phone-verification-redis-atomic-2026-12-27.md` §四明确登记「验证码失败次数计数 `sms:attempt` 仍为 get + set 非原子」的遗留项，并统一收口后端残余的 Redis 多命令非原子写（INCR+EXPIRE、列表 push+expire、验证码读取/消费/计数分离）。
> 范围：`backend/counseling-service`（`PhoneVerificationService`、`TocAuthService`、`LoginLockoutService`、`UsageTimeLimitService`）、`backend/counseling-api`（`RateLimiter`）、`backend/counseling-ai`（`RedisChatMemoryRepository`）及其单测；新增 `backend/counseling-app/src/test/java/com/mindsafe/RedisAtomicityIT.java`；**无 schema/API 路径/配置变更**；修复阶段本地提交未推送/未部署（2026-12-28 负责人批准后已推送 `origin/main` 并部署生产 + 生产定向验证通过，见 DOC-194 `reports/production-deploy-redis-atomic-2026-12-28.md`）。

## 一、缺陷与证据（修复前）

审查后端全部 Redis 读写点（`grep -rn 'increment(|expire(|setIfAbsent|opsForValue().set('`），除已采用 SET NX EX / Lua 的路径（TOC-UP-028/033/043、TOC-049）外，发现以下残余非原子写：

1. **toB `PhoneVerificationService.verifyCode` 失败计数丢更新 + 校验/计数/消费分离（安全控制可绕过）**：
   - 修复前：`get(attemptKey)` → 判断 `>=5` → `get(codeKey)` → 不一致时 `set(attemptKey, attempts+1, 5m)`。并发错误尝试并发读取同一 `attempts` 值再各自写回，丢失更新，5 次上限在并发下可被绕过（6 位验证码可被并发爆破）；
   - 第 5 次失败仅写入 `attempts=5`，验证码仍留存 Redis，直到第 6 次调用才删除（与类注释「5 次失败即废码」不一致）；成功路径的 Lua compare-and-delete 与失败计数检查分离。
   - **真实 Redis 负向对照**（隔离副本恢复旧实现后执行 `RedisAtomicityIT#phoneVerification*`）：`phoneVerificationFifthFailureInvalidatesCodeImmediatelyOnRealRedis` 与 `phoneVerificationConcurrentWrongAttemptsCannotBypassLimitOnRealRedis` **2/2 失败**（均为最终 `verifyCode(phone, code)` 返回 true，`Expecting value to be false but was true`）——证明旧实现下 5 次顺序失败或 8 线程并发错误尝试后，正确的验证码仍能通过校验。
   - 红测（单测）：`PhoneVerificationServiceTest` 13 tests / 4 failures + 3 errors（`verifyCode_success_consumesAtomically` 旧实现仍为 false；`verifyCode_wrongCode_returnsFalse` 未调用脚本；`sendCode_success_sendBeforeWrite`/`sendCode_reservesCooldownBeforeSend` 仍走旧 `set`+`delete`；其余为 `UnnecessaryStubbing`）。
2. **`RateLimiter.tryAcquire`（用户维度与任意键维度双入口）INCR 与 EXPIRE 分离（永久限流风险）**：
   - 修复前：`opsForValue().increment(key)` 后在 `count == 1` 时单独 `redisTemplate.expire(key, window)`；若两次调用之间 Redis 异常/进程中断（或 `expire` 本身抛异常——用户维度该调用不在 try/catch 内），计数键将无 TTL 永久保留，同一用户/IP 窗口过后仍被拒绝，需人工清键。
   - 红测：`RateLimiterTest` 9 tests / 7 failures + 1 error（断言单次 `execute(script, keys, ttlMillis)` 未发生/旧 `increment` 被调用）。
3. **`UsageTimeLimitService.addUsage` INCRBY 与 EXPIRE 分离（跨日不失效、学生永久超限）**：
   - 修复前：`opsForValue().increment(key, seconds)` 后仅在 `total == seconds` 时单独 `redisTemplate.expire(key, 2d)`；两步之间异常被 catch fail-open 吞掉后，`usage:time:*` 键无 TTL，当日累计不再重置，该学生后续对话持续被判超限（未保法时长限制误伤）。
   - 红测：`UsageTimeLimitServiceTest` 15 tests / 3 failures（`addUsage_first`/`addUsage_again`/`addUsage_redisError`）。
4. **`LoginLockoutService.recordFailure` INCR 与 EXPIRE 分离（永久锁定）**：
   - 修复前：`increment(key)` 后 `count==1` 时单独 `expire(key, 15m)`；异常/中断导致计数键无 TTL → 连续失败 5 次后账号/手机号永久锁定，家长/教师无法登录，需人工删 `login_fail:*`。
   - 红测：`LoginLockoutServiceTest` 7 tests / 2 failures（`首次失败设置过期时间`/`非首次失败不重置过期时间` 断言单脚本 `execute` 未发生）。
5. **toC `TocAuthService.verifyCode` 读取比较与消费/计数分离 + attempts INCR/EXPIRE 分离**：
   - 修复前：`get(codeKey)` 后字符串比较；不一致时 `increment(attemptsKey)` + `if==1 expire(attemptsKey, 5m)`（TOC-UP-043 仅修复限流脚本，未覆盖此处）；一致时再执行 Lua compare-and-delete。读取与后续写入分离，并发正确码可与第 5 次失败交错成功；attempts 的 `expire` 与 `increment` 分离；
   - 同时 `sendCode` 为先后 `set(codeKey)` + `delete(attemptsKey)` 两步（中断时新码沿用旧失败计数）。
   - 红测：`TocAuthServiceTest` 22 tests / 4 failures（`sendCodeOk`/`sendCodeAliyunNoEcho` 仍走旧 `set`；`verifyCodeTooManyAttemptsInvalidatesCode`/`verifyCodeWrongAttemptUsesAtomicScript`）。
6. **`RedisChatMemoryRepository.saveAll/append` 列表写与 EXPIRE 分离（记忆永久留存）**：
   - 修复前：`saveAll` 为 `delete` → `rightPushAll` → `expire(2h)` 三步；`append` 为 `rightPush` → `expire(2h)` 两步。若 `expire` 失败/中断，会话记忆 JSON（含对话内容）永久留存于 Redis，违背「TTL 2h 自动清理」与数据最小化；`saveAll` 中间态还会短暂空读。
   - 红测：`RedisChatMemoryRepositoryTest` 9 tests / 4 failures（`saveAll_usesTenantSegmentedKey`/`saveAll_fallsBackToSystemSegment`/`saveAll_serializesWithSchemaVersion`/`append_pushesSingleMessageAndRefreshesTtl` 仍断言旧分步调用）。

## 二、修复内容

统一原则：把「必须一起成功的多步 Redis 写」收敛为单条 Lua 脚本原子执行；键名、TTL 时长、限流阈值与错误文案语义保持不变。

1. **验证码写入 + 清除旧失败计数原子化（toB / toC 相同）**：新增 `STORE_CODE_SCRIPT`（`SET key val EX ttl` + `DEL attemptKey`），`PhoneVerificationService.sendCode`、`TocAuthService.sendCode` 改为单次 `execute`，替代原 `opsForValue().set` + `delete` 两步。
2. **验证码校验单脚本原子化（toB / toC 相同）**：新增 `VERIFY_CODE_SCRIPT`（KEYS: `codeKey`, `attemptKey`；ARGV: 输入码、最大次数 5、TTL 秒）：
   - 无验证码 → 返回 `-1`（错误/已过期）；
   - 失败计数已达上限 → 删除验证码与计数键，返回 `-2`；
   - 与存储值一致 → 原子删除验证码与计数键，返回 `1`（通过，防并发重放）；
   - 不一致 → `INCR attemptKey`，首次 `EXPIRE`（300s），若达到 5 次立即删除验证码与计数键并返回 `-3`，否则返回 `0`。
   - `PhoneVerificationService.verifyCode` 返回 boolean（`1` 才 true；`-2/-3` 记录既有「验证码暴力尝试锁定」告警）；`TocAuthService.verifyCode` 按返回码抛既有业务错误（`-2/-3` →「验证码错误次数过多，请重新获取」，其余 →「验证码错误或已过期」）；第 5 次失败即时废码与文档「5 次失败即废码」一致。
3. **`RateLimiter` 固定窗口原子计数**：新增 `FIXED_WINDOW_SCRIPT`（`INCR` + 首次 `PEXPIRE` 毫秒），两个 `tryAcquire` 重载改为单次 `execute`；保留原 fail-open（异常或 `null` 返回放行 + `mindsafe_ratelimit_failopen_total` 计数）与 30 次/分钟阈值、自定义窗口阈值；键名不变（`ratelimit:{tenant?}:{action}:{userId}` / `ratelimit:{action}:{key}`）。
4. **`UsageTimeLimitService.addUsage` 原子累加**：新增 `ACCUMULATE_USAGE_SCRIPT`（`INCRBY` + 当累计值等于本次增量即首次时 `EXPIRE 172800s`），单次 `execute` 替代 `increment` + 条件 `expire`；保留 fail-open 与计数指标。
5. **`LoginLockoutService.recordFailure` 原子计数**：新增 `RECORD_FAILURE_SCRIPT`（`INCR` + 首次 `EXPIRE 900s`），单次 `execute`；`checkLockout`/`clearFailures` 语义不变。
6. **`RedisChatMemoryRepository` 原子写**：新增 `SAVE_ALL_SCRIPT`（`DEL` + 逐条 `RPUSH` + `PEXPIRE`）与 `APPEND_SCRIPT`（`RPUSH` + `PEXPIRE`）；`saveAll` 空消息/全部序列化失败仍走单条 `delete` 保留全量覆盖语义；`refreshTtl` 单条 `expire` 不变；租户段 key 与 JSON 序列化契约（`schemaVersion=1`）不变。
7. 说明：toB 与 toC 两个验证码服务各自持有脚本常量（与既有 TOC-UP-033/TOC-049 的 CONSUME 脚本模式一致），避免为共享两条短脚本跨服务暴露内部常量（KISS）。

## 三、测试与证据

### 3.1 隔离边界

- 隔离副本 `/private/tmp/mindsafe-redis-atomic-xzfzy1`（`mktemp -d` 本轮新建、`realpath` 与路径一致非符号链接；backend 源码不含 `target` 复制，`~/.m2/repository` `cp -cR` 克隆到副本，`HOME`/`TMPDIR`/`-Dmaven.repo.local`/`-Djava.io.tmpdir` 全部指向副本，离线 `mvn -o`；原树 `backend/*/target` 未触碰，mtime 仍为 2026-12-20 22:35）。
- 本地隔离 PostgreSQL 15.17（随机端口 57979，48/50 迁移跳过需 pgvector 的 `V24__knowledge_base_rag.sql`/`V30__knowledge_review_fields.sql`，先建 `uuid-ossp`/`pgcrypto`；`CI_DB_URL` 外置模式 + `SPRING_FLYWAY_ENABLED=false`）。
- 真实 Redis 7：沿用远程服务器既有 `redis:7-alpine` 镜像启动临时隔离容器（唯一随机名 `mindsafe-it-redis-atomic-<hex>`，`--pull=never -p 127.0.0.1::6379`，无持久卷/无业务数据），临时 SSH 隧道（本地 58043 → 远程 32770，`PING→PONG` 验证）。

### 3.2 单元测试（隔离副本，离线 `mvn -o`）

- **红**：6 个测试类共 75 tests / **24 failures + 4 errors**（`RedisChatMemoryRepositoryTest` 4F/9、`TocAuthServiceTest` 4F/22、`PhoneVerificationServiceTest` 4F+3E/13、`LoginLockoutServiceTest` 2F/7、`UsageTimeLimitServiceTest` 3F/15、`RateLimiterTest` 7F+1E/9），失败原因均为旧实现未走原子脚本/旧行为不符合新契约。
- **绿（定向）**：修复后 6 个测试类 **75/75 passed**（ai 9、service 57、api 9；`TocAuthServiceTest` 22、`PhoneVerificationServiceTest` 13、`LoginLockoutServiceTest` 7、`UsageTimeLimitServiceTest` 15、`RateLimiterTest` 9、`RedisChatMemoryRepositoryTest` 9）。
- **绿（后端全量）**：`mvn -o test` **2675 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 531 / service 1411 / api 603 / app 12；较上轮 2669 +6：PhoneVerification +4、TocAuth +1、RedisChatMemory +1）。
  - 说明：首次全量（仅复制 backend）因隔离副本缺 `data/knowledge-base/01-首批入库语料_v1.md` 使 `KnowledgeCorpusParserTest` 2 例按既有 assumeTrue 条件跳过；补复制 `data/`（44K）后重跑该 2 例通过，最终全量为 0 skipped。

### 3.3 真实 Redis 7 集成测试（隔离 PG + 临时 Redis 容器）

新增 `backend/counseling-app/src/test/java/com/mindsafe/RedisAtomicityIT.java`（`*IT`，CI `mvn verify`/failsafe 自动执行），**7/7 passed**：

| 用例 | 真实 Redis 断言 |
|---|---|
| `phoneVerificationFifthFailureInvalidatesCodeImmediatelyOnRealRedis` | 发送验证码 → 4 次错误后 `sms:code` 仍在、`sms:attempt` TTL 1-300s → 第 5 次错误后 `sms:code`/`sms:attempt` 立即删除 → 正确验证码校验返回 false |
| `phoneVerificationConcurrentWrongAttemptsCannotBypassLimitOnRealRedis` | 8 线程并发错误校验全部 false，结束后 `sms:code`/`sms:attempt` 已删除、正确验证码校验 false（并发不丢更新、无法绕过 5 次上限） |
| `rateLimiterAtomicTtlOnRealRedis` | 用户维度首请求建键且 PTTL 1-60000ms，30 次放行/第 31 次拒绝；任意键维度 5 次放行/第 6 次拒绝且键 PTTL 1-60000ms |
| `usageTimeLimitAtomicTtlOnRealRedis` | `addUsage(10)` → 已用 10s、键 PTTL 1-2 天；再 `addUsage(25)` → 累计 35s、TTL 仍有效 |
| `loginLockoutAtomicTtlOnRealRedis` | 5 次失败后 `login_fail:*`=5、PTTL 1-15 分钟、`checkLockout` 抛「分钟后重试」；`clearFailures` 后键删除 |
| `tocAuthWrongCodeAttemptsAtomicTtlOnRealRedis` | toC 发送验证码 → 第 1 次错误后 `:attempts`=1 且 PTTL 1-5 分钟 → 第 4 次后 =4 → 第 5 次抛「次数过多」且 `toccode:*` 与 `:attempts` 键均删除 |
| `chatMemoryAtomicTtlOnRealRedis` | `saveAll` 两条消息可回读且键 PTTL 1-2h；`append` 后 3 条且 TTL 有效；`deleteByConversationId` 删除键 |

- 同批回归：`PhoneVerificationRedisIT` **3/3**、`TocRedisIntegrationIT` **4/4**、`GuardianConsentFlowIT` **6/6**，合计 **20/20 passed**。
- **真实 Redis 负向对照**：在隔离副本恢复旧 `PhoneVerificationService` 后执行 `RedisAtomicityIT#phoneVerification*` → **2/2 failed**（`Expecting value to be false but was true`，见 §一.1）；恢复修复后 → **7/7 passed**。

### 3.4 清理

- SSH 隧道已退出（本地端口 58043 无监听 CLOSED）；远程临时容器 `docker rm -f`（`REMOVE_RC=0`、按名过滤残留 **0**），生产 `mindsafe-backend/voice/pg/tts/redis` 容器未受影响且 healthy；
- 隔离 PG 已停止（57979 无监听 CLOSED）；隔离副本 `/private/tmp/mindsafe-redis-atomic-xzfzy1` 已删除确认 **ABSENT**；本轮未写入任何隔离目录外的固定临时路径，原树 `target` 未触碰。

## 四、限制

- 未做 Redis 故障注入（如模拟 EXPIRE/脚本执行中断）；原子性保障由「单脚本执行」设计 + 单元断言单次 `execute` + 真实 Redis 行为回归共同验证，CI 推送后将再次执行 `RedisAtomicityIT`（failsafe 自动包含 `*IT`）。
- 修复阶段为本地提交，未推送、未触发 CI、未部署生产（需负责人批准）；2026-12-28 负责人批准后已推送 `origin/main`（CI run 52237334322 success）并部署生产（DOC-194），生产运行镜像由 `sha256:1ea759d0`（TOC-049）更新为 `sha256:dde88875`，本次改动仅涉及 Redis 调用方式，无 schema/API/环境变量变更。
- 短信通道仍为 `SMS_PROVIDER=logging`（真实短信凭据/模板外部阻塞不变）；未对更高并发/压测做容量评估。

## 五、变更文件

| 文件 | 变更 |
|---|---|
| `backend/counseling-service/src/main/java/com/mindsafe/service/sms/PhoneVerificationService.java` | 新增 `STORE_CODE_SCRIPT`/`VERIFY_CODE_SCRIPT`；`sendCode` 原子写码清计数；`verifyCode` 单脚本校验/计数/消费/即时废码 |
| `backend/counseling-service/src/main/java/com/mindsafe/service/toc/TocAuthService.java` | 新增 `STORE_CODE_SCRIPT`/`VERIFY_CODE_SCRIPT`（移除旧 `CONSUME_CODE_SCRIPT`）；`sendCode` 原子写入；`verifyCode` 单脚本原子校验（替代 GET+比较+INCR/消费分离） |
| `backend/counseling-service/src/main/java/com/mindsafe/service/auth/LoginLockoutService.java` | 新增 `RECORD_FAILURE_SCRIPT`；`recordFailure` 原子 INCR+首次 EXPIRE |
| `backend/counseling-service/src/main/java/com/mindsafe/service/usage/UsageTimeLimitService.java` | 新增 `ACCUMULATE_USAGE_SCRIPT`；`addUsage` 原子 INCRBY+首次 EXPIRE |
| `backend/counseling-api/src/main/java/com/mindsafe/api/ratelimit/RateLimiter.java` | 新增 `FIXED_WINDOW_SCRIPT`；两个 `tryAcquire` 重载原子 INCR+首次 PEXPIRE（毫秒窗口） |
| `backend/counseling-ai/src/main/java/com/mindsafe/ai/memory/RedisChatMemoryRepository.java` | 新增 `SAVE_ALL_SCRIPT`/`APPEND_SCRIPT`；`saveAll`/`append` 原子写并设置 TTL |
| `backend/counseling-service/src/test/java/com/mindsafe/service/sms/PhoneVerificationServiceTest.java`、`.../toc/TocAuthServiceTest.java`、`.../auth/LoginLockoutServiceTest.java`、`.../usage/UsageTimeLimitServiceTest.java`、`backend/counseling-api/src/test/java/com/mindsafe/api/ratelimit/RateLimiterTest.java`、`backend/counseling-ai/src/test/java/com/mindsafe/ai/memory/RedisChatMemoryRepositoryTest.java` | 更新为新原子契约断言并补充回归用例（红→绿） |
| `backend/counseling-app/src/test/java/com/mindsafe/RedisAtomicityIT.java` | 新增真实 Redis 7 集成测试 7 例 |
| `reports/redis-atomicity-hardening-2026-12-28.md` | 本报告 |
| `CHANGELOG.md`、`design/BEACON.md`、`design/TASK-TRACKER.md`、`design/05_系统测试指导.md`、`reports/commercial-readiness-2026-12-26.md`、`reports/toc-commercial-release-push-2026-12-26.md` | 同步 TOC-050 / DOC-193 记录 |
