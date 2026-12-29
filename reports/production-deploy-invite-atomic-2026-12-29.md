# 推送与生产部署记录：试用邀请码原子消费（2026-12-29，DOC-198 / OPS-REL-007）

> 任务来源：负责人「批准推送 43679ace、63330d9a 并部署到生产」（2026-12-29）。
> 范围：推送 TOC-052（试用邀请码并发消费原子性修复）提交至 `origin/main` 并等 CI 通过；在远程独立项目 `mindsafe`（`/guju/mindsafe`，`mindsafe` 用户）同步后端源码、重建 backend 镜像并重启验证。
> 边界：未改动 `.env`/密钥、数据库 schema/Flyway 迁移；未触碰共享服务器其他项目/容器；未改前端组件与 tts/voice/student/teacher/admin 组件；本记录不含任何密钥、完整合成邀请码、完整手机号、验证码或 token。

## 一、推送与 CI

- 本地 `main` `63330d9a7dcabb13b23bebebc397da505457ccbf` 推送至 `origin/main`（`eaa21b33..63330d9a`，2 个提交：`43679ace` 代码+测试、`63330d9a` 文档）。
- GitHub Actions CI run **52443956646**（headSha `63330d9a`）**success**：
  - `Backend Build & Test` success：单元测试 **2681 tests**（common 46 / domain 72 / ai 531 / service 1416 / api 604 / app 12，0 failures / 0 errors / 0 skipped）；CI PostgreSQL 16.16 + pgvector **Flyway 完整 50 迁移**；**`TrialInviteCodeAtomicityIT` 2/2**、`AuthFlowIT` 6/6、`RedisAtomicityIT` 8/8 等；failsafe IT 合计 **57 tests，0 failures / 0 errors / 0 skipped**；`BUILD SUCCESS`；覆盖率门禁 Overall line 91% / Core service line 90%。
  - 其余 job 全部 success：四端 `Frontend Build Check`（parent-h5 / student-h5 / teacher-web / admin-web）、`JDK 25 Compile Smoke`、`Dependency Vulnerability Scan`、`Shell Tools Test (scripts)`、`Detect Service Changes`；`Python Services Test (tts/voice)` 与 `Docker Build Smoke (tts/voice)` skipped（未改 tts/voice）；`WeCom Notify on Failure` skipped。

## 二、部署前生产只读核查与回滚保护

- 部署前状态：`mindsafe-backend Up 3 hours (healthy)`，镜像 `mindsafe/backend:local`（`sha256:a1cb95aa…`，上次 TOC-051 部署版本）；`mindsafe-pg`/`mindsafe-redis`/`mindsafe-tts`/`mindsafe-voice` 均 healthy；`.env` `ENCRYPTION_ENABLED=true`、`ENCRYPTION_KEY_VERSION=1`、`SMS_PROVIDER=logging`；`/guju` 磁盘 56%（84G 可用）。
- 远程源码确认仍为修复前：`TrialAuthService.java`/`TrialInviteCodeMapper.java` 中 `consumeOne` 计数均为 0；旧 md5 `TrialAuthService.java`=`ad99404e…`、`TrialInviteCodeMapper.java`=`de7210a6…`；`TrialInviteCodeAtomicityIT.java` 不存在。
- 回滚标签：`docker tag mindsafe/backend:local mindsafe/backend:local-pre-inviteatomic-20261229` → `sha256:a1cb95aaedd4e0f5af6810c15c94716af919c66a56bc00ba392fbfed989bae48`。
- 部署前 DB 备份：`BACKUP_VOLUME=mindsafe_dbbackups /guju/mindsafe/deploy/backup.sh` → `daily/mindsafe_20261229_115305.dump`（311,432 B / 308K），完整性校验通过；暂存副本权限收紧 600；volume 副本存在（311,432 B）。
- 部署前 DB 基线：`toc_family_accounts=0 | toc_child_profiles=0 | users=4 | consent_records=0 | audit_logs=3`（较前次 +1，为 03:00 UTC 每日 `DATA_RETENTION_CLEANUP` 定时审计）`| trial_invite_codes=4 | DEMO2026=100:0:active | parent_accounts=0 | parent_student_links=0`。

## 三、后端部署（远程构建）

1. `backend/` rsync-over-ssh 同步到 `/guju/mindsafe/backend`（排除 `target/`、`.git/`、`tts-service/wheels/`、`.env`、`.env.*`、`__pycache__/`、`.pytest_cache/`、`._*`，未使用 `--delete`；本地 `backend/` 无符号链接；dry-run 仅 4 个变更/新增文件 + 目录 mtime）；同步后 4 个文件远端/本地 md5 全部一致（`TrialAuthService.java` `d1c846bf…`、`TrialInviteCodeMapper.java` `52d87599…`、`TrialAuthServiceTest.java` `ee3de552…`、`TrialInviteCodeAtomicityIT.java` `a7a17657…`）。
2. 远程构建：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend`，日志 `/guju/mindsafe/logs/build-backend-20261229-inviteatomic.log`，`BUILD_RC=0`；新镜像 `sha256:7f77684bcb72d1dbe49431ea53c9278f6e6b2a88d8775d34266cd34b74c1ac60`。
3. 滚动更新：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（`UP_RC=0`）；容器 `healthy`，运行镜像 `sha256:7f77684b…`；仅重建 backend，其余容器未重启。
4. 启动日志：`字段加密服务初始化: 已启用, activeKeyVersion=1`、`Started MindSafeApplication in 11.104 seconds`、`存量明文加密回填完成 ... total=0`；最近 10 分钟 ERROR 计数=1（仅既有 `[SMS-DEV-ONLY]` 启动警示）。

## 四、生产定向验证（合成数据，验证后已清理）

1. **TOC-052 试用邀请码原子消费链路（生产 nginx + backend + 真实 PostgreSQL 16）**：
   - 直接在生产库插入 2 个临时合成邀请码（验证后删除；非 DEMO2026，未影响种子码）：单次码 `IT77…`（`max_uses=1`，`used_count=0`）与共享码 `SHFE…`（`max_uses=3`，`used_count=0`）。
   - **单次码 8 线程并发** `POST /api/v1/auth/trial/register`（age=15、合成昵称前缀 `QAFCE4%`、consentVersion=v0.1）→ **1 个 200 `code=0`**，其余 **400**：1×`code=20004`「邀请码无效或已过期」（并发后读到的状态已绑定）+ 6×`code=20005`「邀请码已达使用上限」（原子消费返回 0）；DB 复核 `used_count=1`、`bound_user_id` 非空；随后顺序重放该码 → **400 `code=20004`**。
   - **共享码 `max_uses=3` 12 线程并发** → **恰好 3 个 200 `code=0`**，9 个 **400 `code=20005`「邀请码已达使用上限」**；DB 复核 `used_count=3`、`bound_user_id` 为空；随后顺序重放该码 → **400 `code=20005`**。
   - DB 复核本次合成注册仅创建 **4 个用户**（1+3）与 **8 条同意记录**（age>=14 每人 `trial_terms`+`guardian_consent`）；`DEMO2026` 全程未使用（仍 `100:0:active`）。
2. 清理：
   - DB：`DELETE consent_records` 8 行、`DELETE users` 4 行、`DELETE trial_invite_codes` 2 行（按本次合成前缀与 code_id 精确删除）；复检基线恢复 **`toc_family_accounts=0 | toc_child_profiles=0 | users=4 | consent_records=0 | audit_logs=3 | trial_invite_codes=4 | DEMO2026=100:0:active | parent_accounts=0 | parent_student_links=0`**；验证期间未新增 `audit_logs` 行。
   - Redis：本次路径无新增 Redis 业务键（邀请码消费为数据库原子更新；失败路径仅业务异常日志）。
3. 部署后检查：5 个 `mindsafe-*` 容器均 `healthy`；`mindsafe-backend` 运行新镜像 `sha256:7f77684b…`；最近 10 分钟 ERROR 计数=1（既有 `SMS-DEV-ONLY` 启动警示）；WARN 为验证期预期的 400 业务异常（`code=20004/20005`）；外部入口 `https://yun.gxjugu.com/health` 200、`/parent/` 200。

## 五、回滚素材（未执行回滚）

- 后端：`docker tag mindsafe/backend:local-pre-inviteatomic-20261229 mindsafe/backend:local && cd /guju/mindsafe/deploy && docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（回滚镜像 `sha256:a1cb95aa…`，对应 TOC-051 版本）。
- 数据库：`backups/daily/mindsafe_20261229_115305.dump`（部署前快照，完整性已校验；本次无 schema 变更）。
- 说明：回滚后端将恢复修复前的邀请码非原子消费实现；仅在需要时按上述命令执行。

## 六、清理与限制

- 未走本地 `deploy.sh`（其 preflight 会执行本地 `mvn compile` 写入原树 `target/`，且后置 `smoke-test.sh` 会向生产写入试用账号/会话）；沿用前次生产部署的「远程同步源码 + 远程构建 + 滚动更新」流程；未在本地创建隔离构建/测试目录。
- 未运行全量 `smoke-test.sh`（避免向生产库写入试用账号/会话）；使用上述针对本次变更的定向验证 + 入口/健康检查。
- 生产定向验证使用临时合成邀请码（直接插入后精确删除）与合成昵称，未触碰真实用户/真实邀请码；验证覆盖单次码与共享码并发竞争、重放拒绝及计数/绑定一致性。
- 短信通道仍为 `SMS_PROVIDER=logging`（真实短信凭据/模板外部阻塞不变）；未验证真实短信送达。
- 本次仅部署后端；parent-h5 / student-h5 / teacher-web / admin-web / tts / voice 无变更未部署。
- 文档同步按既有流程在本地单独提交（未推送）。

## 七、涉及提交

`43679ace`（TOC-052 `TrialInviteCodeMapper.consumeOne` + `TrialAuthService` 原子消费 + `TrialAuthServiceTest` + `TrialInviteCodeAtomicityIT`）、`63330d9a`（TOC-052 文档）；推送 `eaa21b33..63330d9a`；CI run `52443956646` success。
