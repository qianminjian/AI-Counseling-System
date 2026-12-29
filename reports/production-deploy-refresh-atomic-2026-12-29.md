# 推送与生产部署记录：Refresh Token 轮换原子消费（2026-12-29，DOC-196 / OPS-REL-006）

> 任务来源：负责人「批准推送 f77b52f8、ee2bb2f9 并部署到生产」（2026-12-29）。
> 范围：推送 TOC-051（Refresh Token 轮换并发重放修复）提交至 `origin/main` 并等 CI 通过；在远程独立项目 `mindsafe`（`/guju/mindsafe`，`mindsafe` 用户）同步后端源码、重建 backend 镜像并重启验证。
> 边界：未改动 `.env`/密钥、数据库 schema/Flyway 迁移；未触碰共享服务器其他项目/容器；未改前端组件与 tts/voice/student/teacher/admin 组件；本记录不含任何密钥、完整手机号、验证码或 token。

## 一、推送与 CI

- 本地 `main` `ee2bb2f961c8461e17a6602867ff269508905042` 推送至 `origin/main`（`b600c3e1..ee2bb2f9`，2 个提交：`f77b52f8` 代码+测试、`ee2bb2f9` 文档）。
- GitHub Actions CI run **52419821613**（headSha `ee2bb2f9`）**success**：
  - `Backend Build & Test` success：**`RedisAtomicityIT` 8/8**（含新增 TOC-051 8 线程并发 `consumeIfActive` 仅 1 成功用例）、`PhoneVerificationRedisIT` 3/3、`TocRedisIntegrationIT` 4/4、`GuardianConsentFlowIT` 6/6、`TocPostgresIntegrationIT` 7/7、`ContractOpenApiIT` 5/5、`AuthFlowIT` 6/6、`DataRetentionCleanupIT` 2/2、`ConversationRiskFlowIT` 12/12、`NudgeConcurrencyIT` 1/1、`ParentAuthFlowIT` 1/1 等；failsafe IT 合计 **55 tests，0 failures / 0 errors / 0 skipped**；CI PostgreSQL 16 + pgvector 完整 50 迁移 + Redis 7.4.12 service；`BUILD SUCCESS`；覆盖率门禁 Overall line 91% / Core service line 90%。
  - 其余 job 全部 success：四端 `Frontend Build Check`（parent-h5 / student-h5 / teacher-web / admin-web）、`JDK 25 Compile Smoke`、`Dependency Vulnerability Scan`、`Shell Tools Test (scripts)`、`Detect Service Changes`；`Python Services Test (tts/voice)` 与 `Docker Build Smoke (tts/voice)` skipped（未改 tts/voice）；`WeCom Notify on Failure` skipped。

## 二、部署前生产只读核查与回滚保护

- 部署前状态：`mindsafe-backend Up 19 hours (healthy)`，镜像 `mindsafe/backend:local`（`sha256:dde88875…`，上次 TOC-050 部署版本）；`mindsafe-pg`/`mindsafe-redis`/`mindsafe-tts`/`mindsafe-voice` 均 healthy；`.env` `ENCRYPTION_ENABLED=true`、`ENCRYPTION_KEY_VERSION=1`、`SMS_PROVIDER=logging`；`/guju` 磁盘 55%（84G 可用）。
- 远程源码确认仍为修复前：`TokenBlacklistService.java`/`AuthController.java` 中 `consumeIfActive` 计数均为 0；旧 md5 `TokenBlacklistService.java`=`5899a332…`、`AuthController.java`=`e9d797eb…`、`RedisAtomicityIT.java`=`f2599965…`。
- 回滚标签：`docker tag mindsafe/backend:local mindsafe/backend:local-pre-refreshatomic-20261229` → `sha256:dde8887529ec68a809ac6ba8c8526b70bbc3ca1268261abe1a977361cb86b1f1`。
- 部署前 DB 备份：`BACKUP_VOLUME=mindsafe_dbbackups /guju/mindsafe/deploy/backup.sh` → `daily/mindsafe_20261229_085043.dump`（301,288 B / 296K），完整性校验通过；暂存副本权限收紧 600；volume 副本存在（301,288 B）。
- 部署前 DB 基线：`toc_family_accounts=0 | toc_child_profiles=0 | users=4 | consent_records=0 | audit_logs=2 | DEMO2026 used_count=0 | parent_accounts=0 | parent_student_links=0`。

## 三、后端部署（远程构建）

1. `backend/` rsync-over-ssh 同步到 `/guju/mindsafe/backend`（排除 `target/`、`.git/`、`tts-service/wheels/`、`.env`、`.env.*`、`__pycache__/`、`.pytest_cache/`、`._*`，未使用 `--delete`；本地 `backend/` 无符号链接；dry-run 仅 5 个变更文件 + 目录 mtime）；同步后 5 个变更文件远端/本地 md5 全部一致（`TokenBlacklistService.java` `eedbb75f…`、`AuthController.java` `b381a208…`、`AuthControllerTest.java` `e0989a86…`、`TokenBlacklistServiceTest.java` `639c84d6…`、`RedisAtomicityIT.java` `abfed2f1…`）。
2. 远程构建：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend`，日志 `/guju/mindsafe/logs/build-backend-20261229-refreshatomic.log`，`BUILD_RC=0`；新镜像 `sha256:a1cb95aaedd4e0f5af6810c15c94716af919c66a56bc00ba392fbfed989bae48`。
3. 滚动更新：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（`UP_RC=0`）；容器 `healthy`，运行镜像 `sha256:a1cb95aa…`；仅重建 backend，其余容器未重启。
4. 启动日志：`字段加密服务初始化: 已启用, activeKeyVersion=1`、`Started MindSafeApplication in 12.301 seconds`、`存量明文加密回填完成 ... total=0`；无新增 ERROR（仅既有 `[SMS-DEV-ONLY]` 启动警示，最近 10 分钟 ERROR 计数=1）。

## 四、生产定向验证（合成数据，验证后已清理）

1. **TOC-051 Refresh Token 轮换原子消费链路（生产 nginx + backend + 真实 Redis 7）**：
   - 合成手机 `137****9947`：`POST /api/v1/toc/auth/send-code` → **200 `code=0`**（`expiresInSeconds=300`，logging 通道回显）；`POST /api/v1/toc/auth/register` 提交正确码 → **200 `code=0`**，返回 `familyAccountId=98553472-a67c-475f-a0ba-65793c564454` 与双 token（token 未记录）。
   - **8 线程并发** `POST /api/v1/auth/refresh` 使用同一 refresh token → 结果分布 **`(200, code=0) × 1` + `(401, code=20001「令牌已失效，请重新登录」) × 7`**：仅 1 个请求成功换发新双 token，其余 7 个被原子消费拒绝（旧实现并发可全部成功，由红测复现）。
   - 顺序重放已消费旧 refresh token → **401 `code=20001`「令牌已失效，请重新登录」**；成功换发的新 refresh token 使用一次 → **200 `code=0`**；再次重放该新 refresh token → **401 `code=20001`「令牌已失效，请重新登录」**（单次轮换链生效）。
   - 后端日志 WARN 为上述预期 401 业务异常（`GlobalExceptionHandler`），无 ERROR。
2. 清理：
   - DB：按 `family_account_id` 精确 `DELETE FROM tenant_template.toc_family_accounts ...` 1 行（`DELETE 1`）；复检基线恢复 **`toc_family_accounts=0 | toc_child_profiles=0 | users=4 | consent_records=0 | audit_logs=2 | DEMO2026 used_count=0 | parent_accounts=0 | parent_student_links=0`**；验证期间未新增 `audit_logs` 行。
   - Redis：已消费 jti 的 `token:blacklist:jti:*` 键为随机合成 UUID，随 refresh token 剩余有效期 TTL 自动过期，未直连生产 Redis 修改（避免读取/传递密码）。
3. 部署后检查：5 个 `mindsafe-*` 容器均 `healthy`；`mindsafe-backend` 运行新镜像 `sha256:a1cb95aa…`；外部入口 `https://yun.gxjugu.com/health` 200、`/parent/` 200。

## 五、回滚素材（未执行回滚）

- 后端：`docker tag mindsafe/backend:local-pre-refreshatomic-20261229 mindsafe/backend:local && cd /guju/mindsafe/deploy && docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（回滚镜像 `sha256:dde88875…`，对应 TOC-050 版本）。
- 数据库：`backups/daily/mindsafe_20261229_085043.dump`（部署前快照，完整性已校验；本次无 schema 变更）。
- 说明：回滚后端将恢复修复前的 refresh 非原子实现；仅在需要时按上述命令执行。

## 六、清理与限制

- 未走本地 `deploy.sh`（其 preflight 会执行本地 `mvn compile` 写入原树 `target/`，且后置 `smoke-test.sh` 会向生产写入试用账号/会话）；沿用前次生产部署的「远程同步源码 + 远程构建 + 滚动更新」流程；未在本地创建隔离构建/测试目录。
- 未运行全量 `smoke-test.sh`（避免向生产库写入试用账号/会话）；使用上述针对本次变更的定向验证 + 入口/健康检查。
- 生产定向验证覆盖 TOC-051 原子消费在真实生产 Redis 7 上的并发行为（8 并发仅 1 成功 + 重放 401 + 新 token 单次轮换）；刷新流程单元/集成覆盖由 CI run 52419821613（`AuthControllerTest` 34、`TokenBlacklistServiceTest` 8、`RedisAtomicityIT` 8/8、failsafe IT 55）背书。
- 短信通道仍为 `SMS_PROVIDER=logging`（真实短信凭据/模板外部阻塞不变）；未验证真实短信送达。
- 本次仅部署后端；parent-h5 / student-h5 / teacher-web / admin-web / tts / voice 无变更未部署。
- 文档同步按既有流程在本地单独提交（未推送）。

## 七、涉及提交

`f77b52f8`（TOC-051 `TokenBlacklistService.consumeIfActive` + `AuthController.refresh` 原子消费 + 测试）、`ee2bb2f9`（TOC-051 文档）；推送 `b600c3e1..ee2bb2f9`；CI run `52419821613` success。
