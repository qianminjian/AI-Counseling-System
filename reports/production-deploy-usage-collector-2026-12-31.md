# 推送与生产部署记录：计量采集定时任务时间参数绑定修复（2026-12-31，DOC-204 / OPS-REL-010）

> 任务来源：负责人「批准推送 49804529、508b87fe 并部署到生产」（2026-12-31）。
> 范围：推送 TOC-055 提交至 `origin/main` 并等 CI 通过；在远程独立项目 `mindsafe`（`/guju/mindsafe`，`mindsafe` 用户）同步后端源码、重建 backend 镜像并重启验证。
> 边界：未改动 `.env`/密钥、数据库 schema/Flyway 迁移；未触碰共享服务器其他项目/容器；未改前端组件与 tts/voice/student/teacher/admin 组件；本轮生产验证仅等待定时任务触发与只读查询，未写入任何合成数据；本记录不含任何密钥或真实个人信息。

## 一、推送与 CI

- 本地 `main` `508b87fe` 推送至 `origin/main`（`92e8e6f7..508b87fe`，3 个提交：`c23500b9` 文档 DOC-202（作为祖先一并推送，系上一轮 OPS-REL-009 部署记录）、`49804529` TOC-055 代码+测试、`508b87fe` 文档 DOC-203）。
- GitHub Actions CI run **52939489401**（headSha `508b87fe`）**success**：
  - `Backend Build & Test` success：单元测试 **2686 tests**（common 46 / domain 72 / ai 531 / service 1421 / api 604 / app 12，0 failures / 0 errors / 0 skipped）；CI PostgreSQL 16.16 + pgvector **Flyway 完整 50 迁移**（now at version v50）；**`UsageCollectorPostgresIT` 2/2**（真实 PG 验证聚合/窗口边界/失败调用不计/幂等，红 2 errors → CI 绿）；failsafe IT 合计 **66 tests，0 failures / 0 errors / 0 skipped**（较上轮 64 +2）；`BUILD SUCCESS`；覆盖率门禁 Overall line 91% / Core service line 90%。
  - 其余 job 全部 success：四端 `Frontend Build Check`（parent-h5 / student-h5 / teacher-web / admin-web）、`JDK 25 Compile Smoke`、`Dependency Vulnerability Scan`、`Shell Tools Test (scripts)`、`Detect Service Changes`；`Python Services Test (tts/voice)` 与 `Docker Build Smoke (tts/voice)` skipped（未改 tts/voice）；`WeCom Notify on Failure` skipped。

## 二、部署前生产只读核查与回滚保护

- 部署前状态（远程 UTC 09:30:02Z）：`mindsafe-backend` 运行 TOC-054 部署镜像 `sha256:33f947ee…`，Up 2 days (healthy)；`mindsafe-pg`/`mindsafe-redis`/`mindsafe-tts`/`mindsafe-voice` 均 healthy；`.env` `ENCRYPTION_ENABLED=true`、`ENCRYPTION_KEY_VERSION=1`、`SMS_PROVIDER=logging`；`/guju` 磁盘 56%（84G 可用）。
- 远程源码确认仍为修复前：`UsageCollector.java` 中 `OffsetDateTime` 计数 0；旧 md5 `UsageCollector.java`=`8b776b80…`、`UsageCollectorTest.java`=`62ac6602…`、`application-test.yml`=`b5825431…`；`UsageCollectorPostgresIT.java` 不存在；近 48 小时日志含 `UsageCollector` 行 98 条（每 30 分钟定时任务失败）。
- 回滚标签：`docker tag mindsafe/backend:local mindsafe/backend:local-pre-usagecollector-20261231` → `sha256:33f947ee09f894e97b9b798f262e3b024b894f6602e81347f7d02807bdd3dbfd`（对应 TOC-054 版本）。
- 部署前 DB 备份：`BACKUP_VOLUME=mindsafe_dbbackups /guju/mindsafe/deploy/backup.sh` → `daily/mindsafe_20261231_173016.dump`（489,561 B / 480K），完整性校验通过；host 副本权限收紧 600；volume 副本存在（489,561 B），host/volume md5 均为 `04646167d7722bb961bdb7ff8487e763`；备份统计 25 个文件共 11M。
- 部署前 DB 基线：`toc_family_accounts=0 | toc_child_profiles=0 | users=4 | consent_records=0 | audit_logs=5 | trial_invite_codes=4 | DEMO2026=0:100:1:active | parent_accounts=0 | parent_student_links=0 | device=0 | device_bindings=0 | device_bind_codes=0 | device_operations=0 | usage_events=0 | model_call_logs=0`。

## 三、后端部署（远程构建）

1. `backend/` rsync-over-ssh 同步到 `/guju/mindsafe/backend`（排除 `target/`、`.git/`、`tts-service/wheels/`、`.env`、`.env.*`、`__pycache__/`、`.pytest_cache/`、`._*`，未使用 `--delete`；本地 `backend/` 无符号链接；dry-run 仅 4 个变更/新增文件）；同步后 4 个文件远端/本地 md5 全部一致：`UsageCollector.java` `79c143f855a18a48cbcd9bf3b4ef9447`、`UsageCollectorTest.java` `e25a46da816b4636ec7208bc493d839c`、`UsageCollectorPostgresIT.java` `1f76080b4d87da6b97780de8566529b4`（新增）、`application-test.yml` `57633881ce2503f4c2f4061cc726cd8c`；远端 `UsageCollector.java` 中 `OffsetDateTime` 计数 7。
2. 远程构建：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend`，日志 `/guju/mindsafe/logs/build-backend-20261231-usagecollector.log`，`BUILD_RC=0`；新镜像 `sha256:d7baee751d4cf9e82d6458df18b65db2cba90cf81bf3e47f35a301d1d63bad69`。
3. 滚动更新：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（`UP_RC=0`，日志 `/guju/mindsafe/logs/up-backend-20261231-usagecollector.log`）；仅重建 backend（pg/redis/tts/voice 未重启），容器 `healthy`，运行镜像 `sha256:d7baee75…`。
4. 启动日志：`[SMS-DEV-ONLY]` 既有启动警示（ERROR）、`字段加密服务初始化: 已启用, activeKeyVersion=1`、`Started MindSafeApplication in 11.812 seconds`、`存量明文加密回填完成 ... total=0`。

## 四、生产定向验证（只读观察，无合成数据写入）

1. **定时任务触发验证（2026-12-31T10:00:00Z，部署后首个 30 分钟 cron 边界）**：
   - 部署完成于 09:31:49Z，等待至 10:00:20Z 后检查 `mindsafe-backend` 日志（since `2026-12-31T09:31:45Z`）：
     - 日志级别统计：ERROR=1、INFO=23、WARN=204；唯一 ERROR 为既有 `[SMS-DEV-ONLY]` 启动警示；
     - 修复前每 30 分钟出现的 `Unexpected error occurred in scheduled task` / `UsageCollector` / `PSQLException` / `BadSqlGrammar` 计数=**0**（部署前 48 小时 98 条）；
     - 10:00:00Z 调度线程活跃（`AlertEventCollector`/`DegradationEventDetector`/`ServiceHealthProbe` 按既有节奏记录 WARN），该时刻无任何 ERROR——`UsageCollector.collectLlmCalls` 在真实生产 PG16 上已执行成功（旧实现该时刻必抛 `BadSqlGrammarException`）。
2. **DB 只读复核**（10:00Z 后）：`usage_events=0`、`model_call_logs=0`（生产当前无 LLM 调用记录，聚合 `SELECT ... GROUP BY` 返回 0 组 → 写入 0 行属预期）；`users=4`、`audit_logs=5`、`device=0`、`toc_family_accounts=0`、`consent_records=0`、`trial_invite_codes=4` 与部署前基线一致。
3. **部署后健康检查**：5 个 `mindsafe-*` 容器均 healthy；`mindsafe-backend` 运行新镜像 `sha256:d7baee75…`；外部入口 `https://yun.gxjugu.com`：`/health` 200、`/parent/` 200、`/parent/toc/login` 200。
4. 说明：`collectActiveStudents`（每日 00:30 cron）本次窗口未到触发时间，未在生产单独验证；其 JDBC 参数绑定修复与聚合/幂等行为已由 CI PG16.16 `UsageCollectorPostgresIT` 2/2 覆盖；该快照口径与设计差异仍待负责人决策（见 DOC-203 第四节）。

## 五、回滚素材（未执行回滚）

- 后端：`docker tag mindsafe/backend:local-pre-usagecollector-20261231 mindsafe/backend:local && cd /guju/mindsafe/deploy && docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（回滚镜像 `sha256:33f947ee…`，对应 TOC-054 版本）。
- 数据库：`backups/daily/mindsafe_20261231_173016.dump`（部署前快照，完整性已校验；本次无 schema 变更）。
- 说明：回滚后端将恢复修复前的计量采集实现（每 30 分钟定时任务持续失败、`usage_events` 不写入）；仅在需要时按上述命令执行。

## 六、清理与限制

- 未走本地 `deploy.sh`（其 preflight 会执行本地 `mvn compile` 写入原树 `target/`，且后置 `smoke-test.sh` 会向生产写入试用账号/会话）；沿用既有「远程同步源码 + 远程构建 + 滚动更新」流程；本轮未在本地创建隔离构建/测试目录，未写任何本地临时文件。
- 未运行全量 `smoke-test.sh`（避免向生产库写入试用账号/会话）；本轮未写入任何合成数据，仅等待定时任务自然触发并做只读日志/DB/入口检查。
- 生产当前 `model_call_logs=0`，无法在本轮通过生产数据观察 `usage_events` 实际落行；由 CI PG16.16 真实 PG 集成测试 `UsageCollectorPostgresIT`（2/2）覆盖落行与幂等，生产侧以定时任务无异常执行为证。
- 故障期间（UsageCollector 引入以来）历史窗口不会自动回填 `usage_events`；如后续产生 LLM 调用，修复后各 30 分钟窗口将正常写入。
- 短信通道仍为 `SMS_PROVIDER=logging`（真实短信凭据/模板外部阻塞不变）。
- 本次仅部署后端；parent-h5 / student-h5 / teacher-web / admin-web / tts / voice 无变更未部署。
- 文档同步按既有流程在本地单独提交（未推送）。

## 七、涉及提交

`49804529`（TOC-055 `UsageCollector` `OffsetDateTime` 参数绑定修复、`UsageCollectorTest` 断言、新增 `UsageCollectorPostgresIT`、`application-test.yml` 禁用 usage-collector 定时任务）、`508b87fe`（TOC-055 文档 DOC-203）；推送 `92e8e6f7..508b87fe`（含祖先文档提交 `c23500b9` DOC-202）；CI run `52939489401` success。
