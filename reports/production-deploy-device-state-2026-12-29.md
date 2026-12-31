# 推送与生产部署记录：设备在线状态回写与绑定码并发原子化（2026-12-29，DOC-202 / OPS-REL-009）

> 任务来源：负责人「批准推送 93c8a039、92e8e6f7 并部署到生产」（2026-12-29）。
> 范围：推送 TOC-054 提交至 `origin/main` 并等 CI 通过；在远程独立项目 `mindsafe`（`/guju/mindsafe`，`mindsafe` 用户）同步后端源码、重建 backend 镜像并重启验证。
> 边界：未改动 `.env`/密钥、数据库 schema/Flyway 迁移；未触碰共享服务器其他项目/容器；未改前端组件与 tts/voice/student/teacher/admin 组件；本记录不含任何密钥、完整合成手机号、验证码或 token。

## 一、推送与 CI

- 本地 `main` `92e8e6f7` 推送至 `origin/main`（`164f08e1..92e8e6f7`，2 个提交：`93c8a039` 代码+测试、`92e8e6f7` 文档）。
- GitHub Actions CI run **52490619302**（headSha `92e8e6f7`）**success**：
  - `Backend Build & Test` success：单元测试 **2686 tests**（common 46 / domain 72 / ai 531 / service 1421 / api 604 / app 12，0 failures / 0 errors / 0 skipped）；CI PostgreSQL 16.16 + pgvector **Flyway 完整 50 迁移**；**`DeviceStateAtomicityIT` 5/5**、`DeviceBindAtomicityIT` 2/2、`RedisAtomicityIT` 8/8 等；failsafe IT 合计 **64 tests，0 failures / 0 errors / 0 skipped**；`BUILD SUCCESS`；覆盖率门禁 Overall line 91% / Core service line 90%。
  - 其余 job 全部 success：四端 `Frontend Build Check`（parent-h5 / student-h5 / teacher-web / admin-web）、`JDK 25 Compile Smoke`、`Dependency Vulnerability Scan`、`Shell Tools Test (scripts)`、`Detect Service Changes`；`Python Services Test (tts/voice)` 与 `Docker Build Smoke (tts/voice)` skipped（未改 tts/voice）；`WeCom Notify on Failure` skipped。

## 二、部署前生产只读核查与回滚保护

- 部署前状态：`mindsafe-backend` 运行上次 TOC-053 部署镜像（`sha256:57326ae4…`）；`mindsafe-pg`/`mindsafe-redis`/`mindsafe-tts`/`mindsafe-voice` 均 healthy。
- 回滚标签：`docker tag mindsafe/backend:local mindsafe/backend:local-pre-devstate-20261229` → `sha256:57326ae4…`（对应 TOC-053 版本）。
- 部署前 DB 备份：`BACKUP_VOLUME=mindsafe_dbbackups /guju/mindsafe/deploy/backup.sh` → `daily/mindsafe_20261229_172738.dump`（330,042 B / 324K），完整性校验通过；host 副本权限收紧 600；volume 副本存在（330,042 B）。
- 部署前 DB 基线：`toc_family_accounts=0 | toc_child_profiles=0 | users=4 | consent_records=0 | audit_logs=3 | trial_invite_codes=4 | DEMO2026=0:100:0:active | parent_accounts=0 | parent_student_links=0 | device=0 | device_bindings=0 | device_bind_codes=0 | device_operations=0`。

## 三、后端部署（远程构建）

1. `backend/` rsync-over-ssh 同步到 `/guju/mindsafe/backend`（排除 `target/`、`.git/`、`tts-service/wheels/`、`.env`、`.env.*`、`__pycache__/`、`.pytest_cache/`、`._*`，未使用 `--delete`；dry-run 仅 4 个变更/新增文件）；同步后 4 个文件远端/本地 md5 全部一致：`DeviceService.java` `41029f1f9e00f92c8278f77d1bc4da0b`、`DeviceMapper.java` `f9db305d39f3e008a21c0adff77b8d97`、`DeviceServiceTest.java` `2a2d79f51f3a105570bf2e2a1e6a46b7`、`DeviceStateAtomicityIT.java` `cba2109f7961e0510e76ebe6db190de7`（新增）。
2. 远程构建：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend`，日志 `/guju/mindsafe/logs/build-backend-20261229-devstate.log`，`BUILD_RC=0`；新镜像 `sha256:33f947ee09f894e97b9b798f262e3b024b894f6602e81347f7d02807bdd3dbfd`。
3. 滚动更新：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（`UP_RC=0`）；容器 `healthy`，运行镜像 `sha256:33f947ee…`；仅重建 backend，其余容器未重启。
4. 启动日志：`字段加密服务初始化: 已启用, activeKeyVersion=1`、`Started MindSafeApplication in 11.065 seconds`、`存量明文加密回填完成 ... total=0`。

## 四、生产定向验证（合成数据，验证后已清理）

1. **TOC-054 首次上线并发注册（5 台合成设备 × 6 并发）**：
   - 合成 ToC 家庭账号（合成手机 `137****3108`：`POST /api/v1/toc/auth/send-code` → 200 `code=0`；`POST /api/v1/toc/auth/register` → 200 返回 token 与 familyAccountId `af08748e-022c-4e80-aa10-6a485dfc4530`）。
   - 5 台合成设备各自 6 并发无 token `POST /api/v1/device/report/online`（首次注册）：每台结果均为 `[200, 401×5]`（1×200 + 5×401，无 5xx）；DB 复核每台 `device` 行数=1、状态 `ONLINE_UNBOUND`、`device_token` 非空（旧实现并发撞 `uk_device_code` 抛 DuplicateKeyException 500）。
2. **TOC-054 绑定态与绑定码一致性**：
   - device#0：ToC `POST /api/v1/toc/devices/{deviceCode}/bind-code` → 200（返回 6 位验证码）；`POST .../bind` → 200；DB `ONLINE_BOUND`、ACTIVE 绑定=1；
   - 已绑定设备再次 `bind-code` → 400 `code=10002`「设备已绑定，无需生成绑定码」；
   - 带设备 token `reportOnline` → 200 返回 `ONLINE_BOUND`，DB 仍 `ONLINE_BOUND`、ACTIVE 绑定=1。
3. **TOC-054 Race A（unbind + 6 并发 reportOnline，5 轮）**：每轮 `unbind` → 200；并发 `reportOnline` → `[200, 401×5]`（设备行锁串行化：首个成功并轮换凭证，旧 token 请求 401）；每轮终态 DB `ONLINE_UNBOUND`、ACTIVE 绑定=0（旧实现会复活 `ONLINE_BOUND`）；raceA 后 `bind-code` 可再次 200（设备未僵死）。
4. **TOC-054 Race B（bind + 5 并发 reportOnline，5 轮）**：每轮 `bind` → 200；并发 `reportOnline` → `[200, 401×4]`；每轮终态 DB `ONLINE_BOUND`、ACTIVE 绑定=1（旧实现会被覆盖回 `ONLINE_UNBOUND`）。
5. 清理：
   - DB：`DELETE 10; DELETE 11; DELETE 9; DELETE 5; DELETE 1`（依次清理 `device_bindings` / `device_bind_codes` / `device_operations` / `device` / `toc_family_accounts` 的本轮合成行）；最终快照与部署前基线**完全一致**（`SNAPSHOT_RESTORED=True`，`audit_logs` 仍=3）。
   - Redis：合成手机验证码/冷却/限流键随 TTL 自动过期，未直连生产 Redis 修改（避免读取/传递密码）。
   - 临时验证脚本目录 `/private/tmp/mindsafe-prod-verify-*` 已删除并确认 ABSENT。
6. 部署后检查：5 个 `mindsafe-*` 容器均 healthy；`mindsafe-backend` 运行新镜像 `sha256:33f947ee…`；外部入口 `https://yun.gxjugu.com`：`/health` 200、`/parent/` 200、`/parent/toc/login` 200。
   - 最近 10 分钟日志级别统计：ERROR=2、INFO=27、WARN=93。ERROR 共 2 条：①既有 `[SMS-DEV-ONLY]` 启动警示；②`2026-12-29T09:30:00.050Z` 定时任务 `UsageCollector.collectLlmCalls` 失败：`BadSqlGrammarException` / `PSQLException: Can't infer the SQL type to use for an instance of java.time.Instant`。经核对 `UsageCollector.java` 最近提交为 `da0f44bb`（2026-08-11），**非本次 TOC-054 变更引入的既有生产缺陷**；已在本地按 TOC-055 / DOC-203 修复验证（待批准推送部署）。

## 五、回滚素材（未执行回滚）

- 后端：`docker tag mindsafe/backend:local-pre-devstate-20261229 mindsafe/backend:local && cd /guju/mindsafe/deploy && docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（回滚镜像 `sha256:57326ae4…`，对应 TOC-053 版本）。
- 数据库：`backups/daily/mindsafe_20261229_172738.dump`（部署前快照，完整性已校验；本次无 schema 变更）。
- 说明：回滚后端将恢复 TOC-053 对照下的 TOC-054 之前状态（`reportOnline` 无锁状态回写与并发首次上线 500 竞态）；仅在需要时按上述命令执行。

## 六、清理与限制

- 未走本地 `deploy.sh`（其 preflight 会执行本地 `mvn compile` 写入原树 `target/`，且后置 `smoke-test.sh` 会向生产写入试用账号/会话）；沿用既有「远程同步源码 + 远程构建 + 滚动更新」流程；未在本地创建隔离构建/测试目录（验证用临时目录 `/private/tmp/mindsafe-prod-verify-*` 在命令结束时删除，已确认 ABSENT）。
- 未运行全量 `smoke-test.sh`（避免向生产库写入试用账号/会话）；使用上述针对本次变更的定向验证 + 入口/健康检查。
- 生产定向验证使用临时合成 ToC 账号、合成手机号（未触碰真实用户）与合成设备（验证后按本轮 ID 精确删除）。
- 短信通道仍为 `SMS_PROVIDER=logging`（真实短信凭据/模板外部阻塞不变）；未验证真实短信送达。
- 本次仅部署后端；parent-h5 / student-h5 / teacher-web / admin-web / tts / voice 无变更未部署。
- 顺带发现：既有 `UsageCollector` 定时任务因 pgjdbc 无法绑定 `java.time.Instant` 而在生产每次触发失败（见 DOC-203）；本次部署未覆盖该缺陷，待负责人批准后随 TOC-055 推送部署。
- 文档同步按既有流程在本地单独提交（未推送）。

## 七、涉及提交

`93c8a039`（TOC-054 `DeviceService` 行锁与事务化、`DeviceMapper.insertIfAbsent`、`DeviceServiceTest`、`DeviceStateAtomicityIT`）、`92e8e6f7`（TOC-054 文档）；推送 `164f08e1..92e8e6f7`；CI run `52490619302` success。
