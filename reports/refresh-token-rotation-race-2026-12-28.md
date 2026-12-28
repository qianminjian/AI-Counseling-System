# Refresh Token 轮换并发重放修复（2026-12-28，DOC-195 / TOC-051）

> 任务来源：负责人「继续推进商用准备中可在本地完成的事项」（P1-5 持续本地代码审查修复）。延续 TOC-050 Redis 原子性收口方向，审查认证令牌路径时发现 `AuthController.refresh` 的 refresh token 轮换仍为「先查黑名单、签发新 token、再拉黑旧 token」两步非原子操作。
> 范围：`backend/counseling-service/src/main/java/com/mindsafe/service/auth/TokenBlacklistService.java`、`backend/counseling-api/src/main/java/com/mindsafe/api/controller/AuthController.java` 及其单测；`backend/counseling-app/src/test/java/com/mindsafe/RedisAtomicityIT.java` 新增 1 例真实 Redis 用例；**无 schema/API 路径/配置变更**；本地提交未推送、未部署、未发布。

## 一、缺陷与证据（修复前）

1. **refresh token 单次轮换可被并发绕过**：
   - 修复前 `AuthController.refresh` 流程：`parseOrNull` → `tokenBlacklistService.isBlacklisted(jti)`（Redis `HAS_KEY`）→ 校验 ToC 账号状态 → `issueAccessToken` + `issueRefreshToken` → `tokenBlacklistService.blacklist(jti, remainingMs)`（Redis `SET` + PX）。
   - 检查与拉黑是两次独立 Redis 操作，并发使用同一有效 refresh token 时多个请求可同时读到 `isBlacklisted=false`，各自签发一组新的 access + refresh token，随后旧 jti 才被拉黑。已签发的多组新 refresh token 均继续有效（其中被攻击者并发抢换的一组可长期使用），refresh token 单次轮换的防重放语义被破坏，属会话劫持放大面。
   - 同类问题此前已在 TOC-050（验证码/限流/时长/登录锁定/会话记忆）中收口为单脚本原子操作，本项为令牌黑名单路径的残余非原子「检查再写入」。
2. **红测（修复前）**：`AuthControllerTest#refresh_concurrentReplayOnlyOneIssued` 使用真实 `TokenBlacklistService` + 模拟 Redis `hasKey`/`setIfAbsent`（`CyclicBarrier` 让两个线程同时通过 `isBlacklisted` 检查）并发调用 `controller.refresh(sameRefreshToken)`：
   - 结果：**`expected: 1 but was: 2`**（`Tests run: 34, Failures: 1, Errors: 0, Skipped: 0`）——旧实现下两个并发刷新请求均成功换发新令牌。

## 二、修复

- `TokenBlacklistService.consumeIfActive(String tokenId, long remainingMs)`：新增原子消费方法，使用 Redis `SET key "1" NX PX remainingMs`（`opsForValue().setIfAbsent(key, "1", remainingMs, TimeUnit.MILLISECONDS)`）。仅当 jti 尚未消费/拉黑时写入并返回 true；并发只有一个请求成功；`remainingMs <= 0` 返回 false 不写 Redis；Redis 返回 null 按消费失败（fail-closed），异常照旧向上传播。
- `AuthController.refresh`：在类型校验后改为 `if (!tokenBlacklistService.consumeIfActive(parsed.tokenId(), jwtTokenProvider.getRemainingMs(rt)))` 抛 `UNAUTHORIZED`「令牌已失效，请重新登录」；原子消费失败（已使用/已拉黑/已过期）不再签发任何新 token；移除原独立的 `isBlacklisted` 检查与签发后的 `blacklist` 调用。后续顺序保持：ToC 账号 DISABLED 守卫 → 签发新 access+refresh。旧 token 在原子消费成功时已被写入黑名单并带剩余 TTL，无额外拉黑步骤。
- 语义边界：登出 `/logout` 仍用 `blacklist(...)` 显式撤销未使用的 access/refresh；`JwtAuthenticationFilter`、`AlertWebSocketHandler`、`voiceLogin` 仍使用只读 `isBlacklisted(...)`（非轮换路径，不变）；`voiceLogin` 的 7 天设备凭证按设计可重复用于声纹登录，未改为单次消费。
- 取舍：原子消费先于签发新 token；若极端情况下签发阶段异常，旧 refresh token 已不可再用，用户需重新登录（fail-safe，优先保证不产生多组有效令牌）。

## 三、验证（隔离副本，离线 `mvn -o`）

1. **红测**：隔离副本 `AuthControllerTest` 34 tests → **1 failure**（`refresh_concurrentReplayOnlyOneIssued`: expected 1 but was 2）。
2. **绿测（定向）**：`TokenBlacklistServiceTest` **8/8**（新增 4 例：SET NX PX 成功、已消费返回 false、null fail-closed、过期不写）；`AuthControllerTest` **34/34**（更新 4 个 refresh 用例为先原子消费契约 + 新增并发重放用例）。
3. **后端全量单测**：**2680 tests，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 531 / service 1415 / api 604 / app 12；较上轮 2675 增加 5 例：AuthControllerTest +1、TokenBlacklistServiceTest +4）。
4. **真实 Redis 7 集成测试**（隔离本地 PG 15.17 应用 48/50 迁移，跳过需 pgvector 的 V24/V30；远程临时 Redis 7 容器无卷、仅 127.0.0.1 随机端口 + SSH 隧道）：
   - `RedisAtomicityIT` **8/8**（新增 `tokenBlacklistConsumeIfActiveAtomicOnRealRedis`：8 线程并发 `consumeIfActive` 同一 jti 仅 **1** 个返回 true，key 存在且 PTTL 1–60000ms，`isBlacklisted` 为 true，再次消费返回 false）；
   - `PhoneVerificationRedisIT` 3/3、`TocRedisIntegrationIT` 4/4、`GuardianConsentFlowIT` 6/6 → 合计 **21/21**，`BUILD SUCCESS`。
5. **隔离与清理**：临时 Redis 容器 `mindsafe-it-redis-refresh-b4858f2e` 已删除（`RESIDUAL=0`），SSH 隧道已退出，隔离 PG15 已停止，本地端口 62515/62516 CLOSED，隔离目录 `/private/tmp/mindsafe-refresh-race-Vm0F6S` 已删除并确认 ABSENT；生产 `mindsafe-backend/pg/redis/tts/voice` 均 healthy 未受影响；原树 `backend/*/target` mtime 仍为 2026-12-20 22:35 未触碰；未写隔离目录外任何固定临时路径。

## 四、限制与后续

- 生产验证、CI 复核与部署需负责人批准后推送（CI `mvn verify` 将自动执行 `RedisAtomicityIT` 8 例与 failsafe IT）；本轮未推送/未部署。
- 仅修复 refresh token 轮换竞态；access token 过滤/登出/WebSocket 与声纹凭证语义未变（无 API 变化）。
- 若 Redis 不可用，`consumeIfActive` 异常将导致 refresh 返回 500（与修复前 `isBlacklisted` 行为一致），客户端回退重新登录。
- 未调整短信通道、合规文案、schema/配置等外部阻塞项。

## 五、变更文件

| 文件 | 变更 |
|---|---|
| `backend/counseling-service/src/main/java/com/mindsafe/service/auth/TokenBlacklistService.java` | 新增 `consumeIfActive`（Redis SET NX PX 原子消费，TTL=剩余有效期） |
| `backend/counseling-api/src/main/java/com/mindsafe/api/controller/AuthController.java` | `refresh` 改用 `consumeIfActive` 原子消费旧 refresh token；移除两步检查/签发后拉黑 |
| `backend/counseling-service/src/test/java/com/mindsafe/service/auth/TokenBlacklistServiceTest.java` | 新增 4 个 `consumeIfActive` 单测（8/8） |
| `backend/counseling-api/src/test/java/com/mindsafe/api/controller/AuthControllerTest.java` | 更新 refresh 用例为原子消费契约 + 新增并发重放测试（34/34） |
| `backend/counseling-app/src/test/java/com/mindsafe/RedisAtomicityIT.java` | 新增真实 Redis 8 线程并发 `consumeIfActive` 用例（8/8） |
| `reports/refresh-token-rotation-race-2026-12-28.md` | 本报告 |
| `CHANGELOG.md`、`design/BEACON.md`、`design/TASK-TRACKER.md`、`design/05_系统测试指导.md`、`reports/commercial-readiness-2026-12-26.md`、`reports/toc-commercial-release-push-2026-12-26.md` | 同步 TOC-051 / DOC-195 记录 |
