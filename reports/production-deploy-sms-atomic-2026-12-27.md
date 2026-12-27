# 推送与生产部署记录：手机验证码服务 Redis 原子性加固（2026-12-27，DOC-192 / OPS-REL-004）

> 任务来源：负责人「批准推送 940d9acd、7f723a5b 并部署到生产」（2026-12-27）。
> 范围：推送 TOC-049（手机验证码服务并发原子性固化）提交至 `origin/main` 并等 CI 通过；在远程独立项目 `mindsafe`（`/guju/mindsafe`，`mindsafe` 用户）同步后端源码、重建 backend 镜像并重启验证。
> 边界：未改动 `.env`/密钥、数据库 schema/Flyway 迁移；未触碰共享服务器其他项目/容器；未改前端组件；本记录不含任何密钥或真实用户明文。

## 一、推送与 CI

- 本地 `main` `7f723a5b7add852d63424d1a08aaf52ab7ed48ca` 推送至 `origin/main`（`1acffcdf..7f723a5b`，2 个提交）。
- GitHub Actions CI run **52105393512**（headSha `7f723a5b`）**success**：
  - `Backend Build & Test` success：**`PhoneVerificationRedisIT` 3/3**、`ParentAuthFlowIT` 1/1、`DataRetentionCleanupIT` 2/2、`TocPostgresIntegrationIT` 7/7、`TocRedisIntegrationIT` 4/4；failsafe IT 合计 **47 tests，0 failures / 0 errors / 0 skipped**；CI PostgreSQL 16 + pgvector 完整 50 迁移；`BUILD SUCCESS`；覆盖率门禁 Overall line 91% / Core service line 90%。
  - 其余 job 全部 success：四端 `Frontend Build Check`、`JDK 25 Compile Smoke`、`Dependency Vulnerability Scan`、`Shell Tools Test (scripts)`、`Detect Service Changes`；`Python Services Test (tts/voice)` 与 `Docker Build Smoke (tts/voice)` skipped（未改 tts/voice）；`WeCom Notify on Failure` skipped。

## 二、部署前生产只读核查与回滚保护

- 部署前状态：`mindsafe-backend Up 20 minutes (healthy)` 镜像 `mindsafe/backend:local`（`sha256:6850101e…`，上次家长注册修复版本）；`mindsafe-pg`/`mindsafe-redis`/`mindsafe-tts`/`mindsafe-voice` healthy；`.env` `ENCRYPTION_ENABLED=true`、`ENCRYPTION_KEY_VERSION=1`、`SMS_PROVIDER=logging`；远程 `PhoneVerificationService.java` 无 `CONSUME_CODE_SCRIPT`（确认运行修复前代码）。
- 回滚标签：`docker tag mindsafe/backend:local mindsafe/backend:local-pre-smsatomic-20261227`（`sha256:6850101e…`）。
- 部署前 DB 备份：`BACKUP_VOLUME=mindsafe_dbbackups /guju/mindsafe/deploy/backup.sh` → `daily/mindsafe_20261227_200453.dump`（179,023 B）+ 周备份，完整性校验通过；权限收紧 600、目录 700。基线：`users=4`、`consent_records=0`、`audit_logs=1`、`DEMO2026 used_count=0`。

## 三、后端部署（远程构建）

1. `backend/` tar-over-ssh 同步到 `/guju/mindsafe/backend`（`COPYFILE_DISABLE=1`，排除 `target/`、`.env*`、`__pycache__`、`.pytest_cache`、`._*`）；`PhoneVerificationService.java` 远端/本地 md5 一致（`48781507dedeb67776a8e6243df9fa11`）。
2. 远程构建：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend`，日志 `/guju/mindsafe/logs/build-backend-20261227-smsatomic.log`，`BUILD_RC=0`；新镜像 `sha256:1ea759d0e439fd1190b19116a1d77aecad8bca3791231c7c1e242b21a733cff3`。
3. 滚动更新：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（`UP_RC=0`）；容器 `healthy`，运行镜像 `sha256:1ea759d0…`；启动日志：`字段加密服务初始化: 已启用, activeKeyVersion=1`、`Started MindSafeApplication in 11.104 seconds`、`存量明文加密回填完成 ... total=0`；无新增 ERROR（仅既有 `[SMS-DEV-ONLY]` 启动警示）。

## 四、生产定向验证（合成数据，验证后已清理）

1. 首次尝试使用超长昵称（15 字符）调用 `/api/v1/auth/trial/register` 被 Bean Validation 拒绝（HTTP 400 `code=10002`，未落库、未签发 token）——属验证入参长度不符合 `@Size(2-12)`，不作为产品问题登记。
2. 改用合规昵称（7 字符）重新验证：
   - `POST /api/v1/auth/trial/register`（`DEMO2026`，age=9，consentVersion=`v0.1`，合成手机号 `137****6688`）→ **200 `code=0`**，返回 token 与 userId（`b0904163-45da-4b8a-b0d7-5b18c826988f`），`guardianConsentPending` 待办。
   - 并发两个线程同时 `POST /api/v1/auth/guardian-consent/request`（同一合成手机号）→ 返回状态 **`[200, 400]`**：成功响应 `code=0`；被拒响应 **`code=10002`「发送过于频繁，请 60 秒后重试」**（证明生产 `setIfAbsent` 原子冷却抢占生效，仅一次触达短信服务）。
3. 清理：
   - DB：`DELETE consent_records` 1 行（该用户）、`DELETE users` 1 行、`UPDATE trial_invite_codes SET used_count = GREATEST(used_count-1,0) WHERE code='DEMO2026'`（1→0）；基线恢复 **users=4 / consent_records=0 / audit_logs=1 / DEMO2026 used_count=0**；验证期间未新增 `audit_logs` 行。
   - Redis：合成手机号对应的 `sms:code:*`/`sms:cooldown:*` 键随 TTL（5 分钟/60 秒）自动过期，未直连生产 Redis 修改（避免读取/传递密码）。
4. 验证后：后端最近 10 分钟无新增 ERROR（排除既有 SMS-DEV-ONLY），容器 `healthy`；`https://yun.gxjugu.com/parent/` 200。

## 五、回滚素材（未执行回滚）

- 后端：`docker tag mindsafe/backend:local-pre-smsatomic-20261227 mindsafe/backend:local && cd /guju/mindsafe/deploy && docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`。
- 数据库：`backups/daily/mindsafe_20261227_200453.dump`（部署前快照，完整性已校验；本次无 schema 变更）。

## 六、清理与限制

- 本次未在本地创建隔离构建/测试目录（无本地构建；CI 已复核真实 Redis）；未运行全量 `smoke-test.sh`。
- 生产定向验证仅覆盖 `sendCode` 原子冷却（并发 2 请求一成一拒）；Lua `verifyCode` 原子消费由 CI `PhoneVerificationRedisIT` 3/3 与 `GuardianConsentFlowIT` 6/6 在真实 Redis 7 上覆盖。
- 短信通道仍为 `SMS_PROVIDER=logging`（真实短信凭据/模板外部阻塞不变）；未验证真实短信送达。
- 本次只部署后端；parent-h5 / student-h5 / teacher-web / admin-web / tts / voice 无变更。

## 七、涉及提交

`940d9acd`（TOC-049 手机验证码并发原子性加固 + PhoneVerificationRedisIT）、`7f723a5b`（文档）。
