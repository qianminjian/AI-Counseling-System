# 推送与生产部署记录：后端 Redis 原子性收口（2026-12-28，DOC-194 / OPS-REL-005）

> 任务来源：负责人「批准推送并部署到生产」（2026-12-28）。
> 范围：推送 TOC-050（后端 Redis 原子性收口与验证码校验原子化）提交至 `origin/main` 并等 CI 通过；在远程独立项目 `mindsafe`（`/guju/mindsafe`，`mindsafe` 用户）同步后端源码、重建 backend 镜像并重启验证。
> 边界：未改动 `.env`/密钥、数据库 schema/Flyway 迁移；未触碰共享服务器其他项目/容器；未改前端组件与 tts/voice/student/teacher/admin 组件；本记录不含任何密钥、完整手机号、验证码或 token。

## 一、推送与 CI

- 本地 `main` `40d2793c155d7b24beb10a63030af93599f572f4` 推送至 `origin/main`（`a5caaea9..40d2793c`，2 个提交）。
- GitHub Actions CI run **52237334322**（headSha `40d2793c`）**success**：
  - `Backend Build & Test` success：**`RedisAtomicityIT` 7/7**、`PhoneVerificationRedisIT` 3/3、`TocRedisIntegrationIT` 4/4、`GuardianConsentFlowIT` 6/6、`ParentAuthFlowIT` 1/1、`DataRetentionCleanupIT` 2/2、`TocPostgresIntegrationIT` 7/7、`ContractOpenApiIT` 5/5、`AuthFlowIT` 6/6 等；failsafe IT 合计 **54 tests，0 failures / 0 errors / 0 skipped**；CI PostgreSQL 16 + pgvector 完整 50 迁移 + Redis 7.4.12 service；`BUILD SUCCESS`；覆盖率门禁 Overall line 91% / Core service line 90%。
  - 其余 job 全部 success：四端 `Frontend Build Check`、`JDK 25 Compile Smoke`、`Dependency Vulnerability Scan`、`Shell Tools Test (scripts)`、`Detect Service Changes`；`Python Services Test (tts/voice)` 与 `Docker Build Smoke (tts/voice)` skipped（未改 tts/voice）；`WeCom Notify on Failure` skipped。

## 二、部署前生产只读核查与回滚保护

- 部署前状态：`mindsafe-backend Up 18 hours (healthy)`，镜像 `mindsafe/backend:local`（`sha256:1ea759d0…`，上次 TOC-049 部署版本）；`mindsafe-pg`/`mindsafe-redis`/`mindsafe-tts`/`mindsafe-voice` 均 healthy；`.env` `ENCRYPTION_ENABLED=true`、`ENCRYPTION_KEY_VERSION=1`、`SMS_PROVIDER=logging`；`/guju` 磁盘 55%（85G 可用）。
- 远程源码确认仍为修复前：`PhoneVerificationService.java`/`TocAuthService.java` 中新脚本标识 `STORE_CODE_SCRIPT|VERIFY_CODE_SCRIPT` 计数均为 0；旧 md5 `PhoneVerificationService.java`=`48781507…`、`TocAuthService.java`=`30a5b9c1…`。
- 回滚标签：`docker tag mindsafe/backend:local mindsafe/backend:local-pre-redisatomic-20261228` → `sha256:1ea759d0…`。
- 部署前 DB 备份：`BACKUP_VOLUME=mindsafe_dbbackups /guju/mindsafe/deploy/backup.sh` → `daily/mindsafe_20261228_141505.dump`（239,515 B / 236K），完整性校验通过；暂存副本权限收紧 600；volume 副本存在（239,515 B）。
- 部署前 DB 基线：`toc_family_accounts=0 | users=4 | consent_records=0 | audit_logs=2 | DEMO2026 used_count=0 | parent_accounts=0 | parent_student_links=0`。

## 三、后端部署（远程构建）

1. `backend/` rsync-over-ssh 同步到 `/guju/mindsafe/backend`（排除 `target/`、`.git/`、`tts-service/wheels/`、`.env`、`.env.*`、`__pycache__/`、`.pytest_cache/`、`._*`，未使用 `--delete`）；6 个变更主文件与 `RedisAtomicityIT.java` 远端/本地 md5 全部一致（`PhoneVerificationService` `c3302b52…`、`TocAuthService` `d4e4cca4…`、`LoginLockoutService` `b3736008…`、`UsageTimeLimitService` `ccaceb08…`、`RedisChatMemoryRepository` `87ed2ea3…`、`RateLimiter` `9cf60f80…`、`RedisAtomicityIT` `f2599965…`）。
2. 远程构建：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend`，日志 `/guju/mindsafe/logs/build-backend-20261228-redisatomic.log`，`BUILD_RC=0`；新镜像 `sha256:dde8887529ec68a809ac6ba8c8526b70bbc3ca1268261abe1a977361cb86b1f1`。
3. 滚动更新：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（`UP_RC=0`）；容器 `healthy`，运行镜像 `sha256:dde88875…`；仅重建 backend，其余容器未重启。
4. 启动日志：`字段加密服务初始化: 已启用, activeKeyVersion=1`、`Started MindSafeApplication in 11.061 seconds`、`存量明文加密回填完成 ... total=0`；无新增 ERROR（仅既有 `[SMS-DEV-ONLY]` 启动警示）。

## 四、生产定向验证（合成数据，验证后已清理）

1. **ToC 验证码链路（`TocAuthService` STORE_CODE/VERIFY_CODE 单脚本）**：
   - 合成手机 `137****8622`：`POST /api/v1/toc/auth/send-code` → **200 `code=0`**（`expiresInSeconds=300`，logging 通道回显）；随后 `POST /api/v1/toc/auth/register` 提交错误码 #1-#4 → 均 **400 `code=10002`「验证码错误或已过期」**；#5 → **400 `code=10002`「验证码错误次数过多，请重新获取」**；再提交**正确验证码** → **400 `code=10002`「验证码错误或已过期」**（第 5 次失败即时废码生效，未落库）。
   - 合成手机 `137****8636`：`send-code` 200 → 正确验证码 `register` → **200 `code=0`**（返回 token 与 `familyAccountId=4d599f46-09f1-4e3a-add0-cce3e63ce670`）；同一验证码**重放**注册 → **400 `code=10002`「验证码错误或已过期」**（验证码单次消费）；随后精确删除该临时账号（`DELETE 1`）。
2. **toB 验证码链路（`PhoneVerificationService` STORE_CODE/VERIFY_CODE 单脚本 + 冷却）**：
   - `POST /api/v1/auth/trial/register`（`DEMO2026`、age=9、consentVersion=`v0.1`、合成监护人手机 `137****8659`、合规昵称）→ **200 `code=0`**，返回 token、userId `560bb16d-1a58-4724-889b-db5179add8af`、`guardianConsentPending=true`。
   - 并发 2 线程 `POST /api/v1/auth/guardian-consent/request`（同一合成手机）→ 状态 **`[200, 400]`**：成功响应 `code=0`；被拒响应 **400 `code=10002`「发送过于频繁，请 60 秒后重试」**（`setIfAbsent` 原子冷却生效）。
   - 从 backend logging 日志读取该合成手机本次验证码（仅合成验证码，不落入文档）→ 8 线程并发 `POST /api/v1/auth/guardian-consent/confirm` 提交错误码 → **8/8 返回 401 `code=20001`「验证码错误或已过期」**，后端日志出现新脚本告警「验证码暴力尝试锁定: phone=137****8659, attempts=5」→ 随后提交**正确验证码** → **401 `code=20001`「验证码错误或已过期」**（并发错误尝试未绕过 5 次上限，且第 5 次失败即时废码；未写入同意记录/审计）。
3. 清理：
   - DB：`DELETE consent_records` 1 行（该临时用户 `trial_terms`）、`DELETE users` 1 行、`DELETE toc_family_accounts` 1 行、`UPDATE trial_invite_codes SET used_count = GREATEST(used_count-1,0) WHERE code='DEMO2026'`（1→0）；复检基线恢复 **`toc_family_accounts=0 | users=4 | consent_records=0 | audit_logs=2 | DEMO2026 used_count=0 | parent_accounts=0 | parent_student_links=0`**；验证期间未新增 `audit_logs` 行。
   - Redis：合成手机对应的 `sms:code:*`/`sms:attempt:*`/`sms:cooldown:*`/`toccode:*`/`toccode:*:attempts` 及限流键随 TTL（60 秒/5 分钟）自动过期，未直连生产 Redis 修改（避免读取/传递密码）。
4. 部署后检查：5 个 `mindsafe-*` 容器均 `healthy`；`mindsafe-backend` 运行新镜像 `sha256:dde88875…`；最近 10 分钟 ERROR 行（排除既有 `SMS-DEV-ONLY` 启动警示）= **0**（WARN 为本次合成验证告警及既有监控探测 nginx/prometheus 不可达噪声）；外部入口 `https://yun.gxjugu.com/parent/` 200、`/parent/toc/login` 200、`/health` 200。

## 五、回滚素材（未执行回滚）

- 后端：`docker tag mindsafe/backend:local-pre-redisatomic-20261228 mindsafe/backend:local && cd /guju/mindsafe/deploy && docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（回滚镜像 `sha256:1ea759d0…`，对应 TOC-049 版本）。
- 数据库：`backups/daily/mindsafe_20261228_141505.dump`（部署前快照，完整性已校验；本次无 schema 变更）。
- 说明：回滚后端将恢复修复前的 Redis 非原子实现；仅在需要时按上述命令执行。

## 六、清理与限制

- 未走本地 `deploy.sh`（其 preflight 会执行本地 `mvn compile` 写入原树 `target/`，且后置 `smoke-test.sh` 会向生产写入试用账号/会话）；沿用前次生产部署的「远程同步源码 + 远程构建 + 滚动更新」流程；未在本地创建隔离构建/测试目录。
- 未运行全量 `smoke-test.sh`（避免向生产库写入试用账号/会话）；使用上述针对本次变更的定向验证 + 入口/健康检查。
- 生产定向验证覆盖 ToC 验证码（`TocAuthService`）与 toB 监护人同意验证码（`PhoneVerificationService`）在真实生产 Redis 7 上的新单脚本行为；`RateLimiter`/`UsageTimeLimitService`/`LoginLockoutService`/`RedisChatMemoryRepository` 的原子 TTL 行为由本地隔离 Redis 7 IT（`RedisAtomicityIT` 7/7）+ CI failsafe IT 覆盖，未在生产逐项造数验证（避免影响真实数据）。
- 短信通道仍为 `SMS_PROVIDER=logging`（真实短信凭据/模板外部阻塞不变）；未验证真实短信送达。
- 本次仅部署后端；parent-h5 / student-h5 / teacher-web / admin-web / tts / voice 无变更未部署。
- 未执行本地 `git push` 之外的任何发布动作；文档提交按既有流程单独在本地记录提交（未推送）。

## 七、涉及提交

`df617526`（TOC-050 后端 Redis 原子性收口与验证码校验原子化 + `RedisAtomicityIT`）、`40d2793c`（TOC-050 文档）；推送 `a5caaea9..40d2793c`；CI run `52237334322` success。
