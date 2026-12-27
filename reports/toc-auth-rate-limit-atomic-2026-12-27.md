# toC 登录限流原子 INCR+EXPIRE 修复（2026-12-27，DOC-183 / TOC-UP-043）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；审查 ToC 认证速率限制 Redis 操作，按隔离边界先红后绿并真实 Redis 复核。
> 范围：`TocAuthService`、单测、真实 Redis 集成测试；无 schema/API 路径/`.env` 变更；未推送、未部署、未发布。

## 一、缺陷与证据（修复前）

- 代码事实：`TocAuthService.rateLimitCheck` 先 `redisTemplate.opsForValue().increment(key)`，仅在返回 `1` 时单独 `redisTemplate.expire(key, 60s)`。
- 风险：INCR 与 EXPIRE 非原子；若首次请求后 `expire` 因网络抖动/进程中断/异常未执行，计数键将无 TTL 永久保留；同一手机号累计超过 10 次后（即使之后时间过去）每次都返回「操作过于频繁，请稍后再试」，形成永久限流锁定（需人工删 Redis 键）。
- 既有测试仅验证非法手机号不写限流键，未覆盖限流脚本原子性。

## 二、修复内容

- `TocAuthService` 新增 `RATE_LIMIT_SCRIPT`（Lua）：
  ```
  local c = redis.call('incr', KEYS[1])
  if c == 1 then redis.call('expire', KEYS[1], ARGV[1]) end
  return c
  ```
- `rateLimitCheck` 改用 `redisTemplate.execute(RATE_LIMIT_SCRIPT, List.of(key), String.valueOf(60))` 单次原子执行；计数仍为每分钟最多 10 次，超限抛既有业务错误「操作过于频繁，请稍后再试」；移除非原子 `increment`/`expire` 调用与未用 `TimeUnit` 导入。
- 验证码消费 Lua、发送冷却 SETNX 逻辑不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-local-7wbgmA`）

- 隔离边界：mktemp 新建、realpath 一致非符号链接；`mvn -o` 离线（`~/.m2` 克隆到副本）；本地隔离 PostgreSQL 15.17（随机端口，48/50 迁移跳过需 pgvector 的 V24/V30，`CI_DB_URL` 外置模式 + Flyway 关闭）；真实 Redis 使用远程服务器已有 `redis:7-alpine` 镜像启动临时隔离容器（仅 `127.0.0.1` 随机端口，无持久卷/无业务数据），SSH 临时隧道连接；用后全部清理。
- 红测（修复前）：`TocAuthServiceTest` 19 tests / 1 failure——`rateLimitUsesAtomicScript` 失败（旧实现走 `valueOps.increment` 且未触发限流异常）。
- 绿测（修复后）：
  - `TocAuthServiceTest` **19 passed**（新增 TOC-UP-043 用例断言 `execute` 返回 11 时抛「操作过于频繁」，且不调用 `valueOps.increment`/`redisTemplate.expire`）；
  - 后端全量单测 **2651 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 530 / service 1388 / api 603 / app 12）；
  - 真实 Redis 集成：`TocRedisIntegrationIT` 新增 `rateLimitAtomicTtlOnRealRedis`（连续 11 次 `sendCode`，前 10 次受 60s 冷却/成功路径处理，第 11 次被限流拒绝；`ratelimit:toc:auth:{phone}` 存在且 TTL 1-60s；短信仅发送 1 次），全套 **4 tests passed**；`TocPostgresIntegrationIT` **6 tests passed**；合计 failsafe **10/10 passed**。
- 清理：SSH 隧道退出（无监听）、远程临时 Redis 容器删除、本地 PG 停止、隔离副本删除 **ABSENT**。

## 四、限制

- 未做 Redis 故障/超时下的限流降级压测（既有行为为异常上抛，保持一致）；未修改 toB `PhoneVerificationService` 等非 ToC 限流实现。
- 本次为本地提交，未推送 CI；CI 将在 `mvn verify` 中执行新增 4 例 Redis IT（需推送后确认）。

## 五、变更文件

| 文件 | 变更 |
|---|---|
| `backend/counseling-service/src/main/java/com/mindsafe/service/toc/TocAuthService.java` | 新增 `RATE_LIMIT_SCRIPT`；限流改用单次原子执行 |
| `backend/counseling-service/src/test/java/com/mindsafe/service/toc/TocAuthServiceTest.java` | 新增 TOC-UP-043 限流脚本用例 |
| `backend/counseling-app/src/test/java/com/mindsafe/TocRedisIntegrationIT.java` | 新增真实 Redis 限流 TTL 用例（总计 4 例） |
| `reports/toc-auth-rate-limit-atomic-2026-12-27.md` | 本报告 |
