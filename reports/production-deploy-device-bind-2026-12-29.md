# 推送与生产部署记录：设备绑定失败计数与并发绑定原子化（2026-12-29，DOC-200 / OPS-REL-008）

> 任务来源：负责人「批准推送 247c016c、422a81a5 并部署到生产」（2026-12-29）。
> 范围：推送 TOC-053 提交至 `origin/main` 并等 CI 通过；在远程独立项目 `mindsafe`（`/guju/mindsafe`，`mindsafe` 用户）同步后端源码、重建 backend 镜像并重启验证。
> 边界：未改动 `.env`/密钥、数据库 schema/Flyway 迁移；未触碰共享服务器其他项目/容器；未改前端组件与 tts/voice/student/teacher/admin 组件；本记录不含任何密钥、完整合成手机号、验证码或 token。

## 一、推送与 CI

- 本地 `main` `422a81a5f8225fbe20479b049fde3674a576f8bc` 推送至 `origin/main`（`c9d9826b..422a81a5`，2 个提交：`247c016c` 代码+测试、`422a81a5` 文档）。
- GitHub Actions CI run **52469404200**（headSha `422a81a5`）**success**：
  - `Backend Build & Test` success：单元测试 **2683 tests**（common 46 / domain 72 / ai 531 / service 1418 / api 604 / app 12，0 failures / 0 errors / 0 skipped）；CI PostgreSQL 16.16 + pgvector **Flyway 完整 50 迁移**；**`DeviceBindAtomicityIT` 2/2**、`AuthFlowIT` 6/6、`RedisAtomicityIT` 8/8、`TrialInviteCodeAtomicityIT` 2/2、`ParentAuthFlowIT` 1/1 等；failsafe IT 合计 **59 tests，0 failures / 0 errors / 0 skipped**；`BUILD SUCCESS`；覆盖率门禁 Overall line 91% / Core service line 90%。
  - 其余 job 全部 success：四端 `Frontend Build Check`（parent-h5 / student-h5 / teacher-web / admin-web）、`JDK 25 Compile Smoke`、`Dependency Vulnerability Scan`、`Shell Tools Test (scripts)`、`Detect Service Changes`；`Python Services Test (tts/voice)` 与 `Docker Build Smoke (tts/voice)` skipped（未改 tts/voice）；`WeCom Notify on Failure` skipped。

## 二、部署前生产只读核查与回滚保护

- 部署前状态：`mindsafe-backend Up 3 hours (healthy)`，镜像 `mindsafe/backend:local`（`sha256:7f77684b…`，上次 TOC-052 部署版本）；`mindsafe-pg`/`mindsafe-redis`/`mindsafe-tts`/`mindsafe-voice` 均 healthy；`.env` `ENCRYPTION_ENABLED=true`、`ENCRYPTION_KEY_VERSION=1`、`SMS_PROVIDER=logging`；`/guju` 磁盘 56%（84G 可用）。
- 远程源码确认仍为修复前：`DeviceService.java` 中 `requireDeviceForUpdate` 计数 0、`bind` 无 `noRollbackFor`（文件内仅 unbind 的 1 处既有 `noRollbackFor`）；旧 md5 `DeviceService.java`=`ada5275f…`、`DeviceServiceTest.java`=`80ef4341…`；`DeviceBindAtomicityIT.java` 不存在。
- 回滚标签：`docker tag mindsafe/backend:local mindsafe/backend:local-pre-devbinding-20261229` → `sha256:7f77684b…`（对应 TOC-052 版本）。
- 部署前 DB 备份：`BACKUP_VOLUME=mindsafe_dbbackups /guju/mindsafe/deploy/backup.sh` → `daily/mindsafe_20261229_150614.dump`（322,175 B / 316K），完整性校验通过；host 副本权限收紧 600；volume 副本存在（322,175 B）。
- 部署前 DB 基线：`toc_family_accounts=0 | toc_child_profiles=0 | users=4 | consent_records=0 | audit_logs=3 | trial_invite_codes=4 | DEMO2026=100:0:active | parent_accounts=0 | parent_student_links=0 | device=0 | device_bindings=0 | device_bind_codes=0`。

## 三、后端部署（远程构建）

1. `backend/` rsync-over-ssh 同步到 `/guju/mindsafe/backend`（排除 `target/`、`.git/`、`tts-service/wheels/`、`.env`、`.env.*`、`__pycache__/`、`.pytest_cache/`、`._*`，未使用 `--delete`；本地 `backend/` 无符号链接；dry-run 仅 3 个变更/新增文件）；同步后 3 个文件远端/本地 md5 全部一致（`DeviceService.java` `ea2980ce…`、`DeviceServiceTest.java` `4717b4f6…`、`DeviceBindAtomicityIT.java` `e369da86…`）；远端 `DeviceService.java` 中 `requireDeviceForUpdate` 计数 4。
2. 远程构建：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend`，日志 `/guju/mindsafe/logs/build-backend-20261229-devbinding.log`，`BUILD_RC=0`；新镜像 `sha256:57326ae4d3c969ef6a43d01e53519aa4fe1e113ab8e9a963a799126936a425ed`。
3. 滚动更新：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（`UP_RC=0`）；容器 `healthy`，运行镜像 `sha256:57326ae4…`；仅重建 backend，其余容器未重启。
4. 启动日志：`字段加密服务初始化: 已启用, activeKeyVersion=1`、`Started MindSafeApplication in 10.604 seconds`、`存量明文加密回填完成 ... total=0`；最近 10 分钟 ERROR 计数=1（仅既有 `[SMS-DEV-ONLY]` 启动警示）。

## 四、生产定向验证（合成数据，验证后已清理）

1. **TOC-053 失败计数/锁定落库（生产 nginx + backend + 真实 PostgreSQL 16）**：
   - 合成 ToC 家庭账号（合成手机 `137****9967`：`POST /api/v1/toc/auth/send-code` → 200 `code=0` 回显；`POST /api/v1/toc/auth/register` → 200 返回 token 与 familyAccountId）+ 生产库直接插入 1 个临时合成设备（`status=ONLINE_UNBOUND`，验证后按 ID 精确删除；非真实设备）。
   - `POST /api/v1/toc/devices/{deviceCode}/bind-code` → 200 `code=0`（返回 6 位验证码）；连续 3 次错误码 `POST .../bind` → 均 400 `code=10002`，提示依次「验证码错误，剩余 2 次机会」「验证码错误，剩余 1 次机会」「验证码错误，已锁定 5 分钟」；DB 复核 `device_bind_codes`：**`fail_count=3`、`locked_until` 非空**（旧实现此处因事务回滚为 0/NULL）。
   - 锁定期内提交**正确验证码** → 400 `code=10002`「验证码已锁定，请稍后再试」；DB `device_bindings` 计数=0。
2. **TOC-053 双未使用验证码并发绑定（3 轮，各用独立合成设备）**：
   - 每轮 `bind-code` 两次（间隔 50ms，得到 A(旧)/B(新) 两个 6 位未使用码，distinct=yes），用双线程 Barrier 同时 `POST .../bind`：线程 B 持新码、线程 A 持旧码。
   - 第 1 轮：B → **200 `code=0`**，A → **400 `code=10002`「设备已绑定」**；DB `ACTIVE` 绑定=1、已消费验证码=1、设备状态 `ONLINE_BOUND`。
   - 第 2/3 轮：B → **200 `code=0`**，A → **400 `code=10002`「验证码错误，剩余 2 次机会」**（A 先取得设备行锁时命中最新码 B，哈希不匹配被拒；B 随后成功）；DB `ACTIVE` 绑定=1、已消费验证码=1、设备状态 `ONLINE_BOUND`。
   - 3 轮均未出现旧实现的双 200/双 ACTIVE 绑定（旧实现并发缺陷红测 `expected: 1L but was: 2L` 由本地隔离 PG15 与 CI `DeviceBindAtomicityIT` 覆盖）。
3. 清理：
   - DB：`DELETE device_bindings` / `device_bind_codes` / `device`（按本轮合成 device_id 精确删除）、`DELETE toc_family_accounts WHERE family_account_id=…`（按本轮合成账号精确删除）；复检基线恢复 **`toc_family_accounts=0 | toc_child_profiles=0 | users=4 | consent_records=0 | audit_logs=3 | trial_invite_codes=4 | DEMO2026=100:0:active | parent_accounts=0 | parent_student_links=0 | device=0 | device_bindings=0 | device_bind_codes=0`**；验证期间未新增 `audit_logs` 行。
   - Redis：合成手机验证码/冷却/限流键与 `toccode:` 前缀键随 TTL（60 秒/5 分钟）自动过期，未直连生产 Redis 修改（避免读取/传递密码）。
4. 部署后检查：5 个 `mindsafe-*` 容器均 healthy；`mindsafe-backend` 运行新镜像 `sha256:57326ae4…`；最近 10 分钟 ERROR 计数=1（既有 `SMS-DEV-ONLY` 启动警示）；WARN 为验证期预期的 400 业务异常（`code=10002`）及既有 Prometheus/AlertManager/nginx 探测噪声；外部入口 `https://yun.gxjugu.com/health` 200、`/parent/` 200、`/parent/toc/login` 200。

## 五、回滚素材（未执行回滚）

- 后端：`docker tag mindsafe/backend:local-pre-devbinding-20261229 mindsafe/backend:local && cd /guju/mindsafe/deploy && docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（回滚镜像 `sha256:7f77684b…`，对应 TOC-052 版本）。
- 数据库：`backups/daily/mindsafe_20261229_150614.dump`（部署前快照，完整性已校验；本次无 schema 变更）。
- 说明：回滚后端将恢复修复前的设备绑定实现（失败计数被回滚 + 并发双绑定竞态）；仅在需要时按上述命令执行。

## 六、清理与限制

- 未走本地 `deploy.sh`（其 preflight 会执行本地 `mvn compile` 写入原树 `target/`，且后置 `smoke-test.sh` 会向生产写入试用账号/会话）；沿用前次生产部署的「远程同步源码 + 远程构建 + 滚动更新」流程；未在本地创建隔离构建/测试目录（验证用临时目录 `/private/tmp/mindsafe-prod-verify-*` 在命令结束时删除，已确认 ABSENT）。
- 未运行全量 `smoke-test.sh`（避免向生产库写入试用账号/会话）；使用上述针对本次变更的定向验证 + 入口/健康检查。
- 生产定向验证使用临时合成 ToC 账号、合成手机号（未触碰真实用户）与直接插入的合成设备（验证后按 ID 精确删除）；首次验证脚本因 shell 数组差异报错时已即时清理中途创建的 1 个合成 ToC 账号与临时目录（未插入任何设备、未修改其他数据），随后以 bash 重跑通过。
- 短信通道仍为 `SMS_PROVIDER=logging`（真实短信凭据/模板外部阻塞不变）；未验证真实短信送达。
- 本次仅部署后端；parent-h5 / student-h5 / teacher-web / admin-web / tts / voice 无变更未部署。
- 文档同步按既有流程在本地单独提交（未推送）。

## 七、涉及提交

`247c016c`（TOC-053 `DeviceService` 失败计数落库 + 设备行锁 + `DeviceServiceTest` + `DeviceBindAtomicityIT`）、`422a81a5`（TOC-053 文档）；推送 `c9d9826b..422a81a5`；CI run `52469404200` success。
