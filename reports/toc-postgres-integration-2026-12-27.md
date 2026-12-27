# toC 本地 PostgreSQL 集成复核报告（2026-12-27，DOC-173 / TOC-INT-001）

> 任务来源：负责人「继续，先做本地 PostgreSQL 集成复核」。目标：在不接触远程/生产数据、不安装软件、不联网下载的边界内，用本机已安装 PostgreSQL 15.17 与隔离副本，验证近期 ToC 后端 SQL/事务修复在真实数据库与真实 Spring 事务代理下的行为。
> 范围：`backend/counseling-app/src/test/java/com/mindsafe/TocPostgresIntegrationIT.java`（新增 IT）+ 报告/文档；未改生产代码、未改 `.env`/密钥/schema 迁移/API；未推送、未部署、未发布。

## 一、执行环境与隔离边界

- 隔离副本：`/private/tmp/mindsafe-pg-rem-4j0sQJ`（`mktemp -d` 原子新建，`pwd -P` 一致，非符号链接，0 个符号链接，约 870M；rsync 排除 `.git/node_modules/target/dist/coverage/.swc/.env*/tmp/logs/reports/.DS_Store/.ae-state/.serena/.pytest_cache/.design-qa`；`cp -cR` 克隆 `~/.m2/repository` 到副本内 `home/.m2`）。
- 数据库：本机 `/opt/homebrew/bin/initdb` / `pg_ctl` / `postgres`（PostgreSQL 15.17 Homebrew），数据目录 `$T/pgdata`、Unix socket `$T/pgsock`、TCP 仅 `127.0.0.1`、随机空闲端口 64271（Python bind(0) 获取）；启动前端口无监听；参数 `fsync=off synchronous_commit=off full_page_writes=off`；所有日志/数据均在副本内；环境重定向 `HOME/XDG_CACHE_HOME/TMPDIR/npm_config_cache/MAVEN_OPTS(java.io.tmpdir,user.home)`；`mvn -o` 离线，无联网安装。
- 数据库迁移：在隔离库 `mindsafe_test` 按版本顺序直接执行 48 个 SQL 迁移（V1~V50 中跳过 `V24__knowledge_base_rag.sql` 与 `V30__knowledge_review_fields.sql`，因本机 PostgreSQL 未安装 pgvector，`vector` 扩展不可用）；全部 48 个成功，`tenant_template` 共 37 张表。Spring Boot 集成测试以 `SPRING_FLYWAY_ENABLED=false` 启动（schema 已由上述迁移建好）。
- 运行方式：利用现有 `AbstractIntegrationTest` 的 `CI_DB_URL` 外置数据库模式，设置 `CI_DB_URL=jdbc:postgresql://127.0.0.1:64271/mindsafe_test`、`CI_DB_USERNAME=postgres`、`CI_DB_PASSWORD=postgres`、`CI_REDIS_HOST=127.0.0.1`、`CI_REDIS_PORT=6379`（本机无 Redis 服务，仅配置占位；本次测试不依赖 Redis 断言）；离线 `mvn -o -pl counseling-app failsafe:integration-test failsafe:verify -Dit.test=TocPostgresIntegrationIT`。
- 清理：停止隔离 PostgreSQL（`pg_ctl stop -m fast`，`pg_isready` 确认停止、lsof 端口无监听），复核副本类型/realpath/符号链接后 `/bin/rm -r -- "$T"` 删除并确认 **ABSENT**；原树 `target/dist/coverage` 未触碰。

## 二、复核结果（全部通过）

### 2.1 Spring 上下文与集成测试

- Spring Boot 完整应用上下文在真实 PostgreSQL 上成功启动（测试 profile；无 Redis 进程仅产生连接未使用的非阻断状态；启动日志含 `LoggingSmsService` 非生产警示，属预期）。
- 新增 `TocPostgresIntegrationIT`（继承 `AbstractIntegrationTest`，真实 `JdbcTemplate` + 真实 MyBatis-Plus Mapper + 真实 Spring 事务代理）**5 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**；运行两次（首次及恢复后最终）均通过。

| 用例 | 覆盖项 | 真实 PostgreSQL/事务断言 |
|---|---|---|
| `factoryReset_clearsServerUrlAndUnbindsInRealPostgres` | TOC-UP-027 | 插入 `ONLINE_BOUND` 且 `server_url` 非空的设备 + ACTIVE 绑定；调用真实 `DeviceService.factoryReset` 后数据库 `status=UNACTIVATED`、`server_url IS NULL`（显式 SET 生效）、绑定 `UNBOUND`、`device_operations` 有 `factory-reset` 审计行 |
| `updateProfile_clearsNullableFieldsAndZeroRowsInRealPostgres` | TOC-UP-034 / TOC-UP-015 | 真实 `TocFamilyService.createProfile`/`updateProfile` 将 age/gender/interests 置空后数据库三列均为 NULL 且昵称更新；删除档案行后调用真实 `TocChildProfileMapper.updateProfileFields` 返回 **0 行**（0 行守卫依据） |
| `unbindBizExceptionDoesNotMarkOuterTransactionRollbackOnlyInRealPostgres` | TOC-032 | `TransactionTemplate` 外层事务内依次调用 Spring 代理 `TocDeviceService.unbind` 与 `DeviceService.unbind`（不存在的设备码抛 `BizException` 并 catch），随后在同一外层事务插入新账号；外层提交成功且新账号可查——对照证明不再触发 `UnexpectedRollbackException` |
| `privacyDeleteAllData_commitsAcrossRealPostgresTables` | TOC-UP-007 / TOC-032 | 真实账号 + 档案（含影子用户/同意）+ `ONLINE_BOUND` 家庭设备绑定 + 偏好；调用 `TocPrivacyService.deleteAllData` 后账号 `DISABLED`、档案/影子用户/同意/偏好计数 0、设备 `ONLINE_UNBOUND`、绑定 `UNBOUND`，跨表事务提交成功 |
| `devicePreferences_explicitNullClearsFieldsInRealPostgres` | TOC-UP-021 | 真实 `DevicePreferenceService.setPreferences` 先写入 volume/persona/dialogue，再显式置 null；数据库三列均为 NULL |

### 2.2 回归对照（验证集成测试能捕获原缺陷）

- 仅在隔离副本中临时把 `DeviceService.unbind` / `TocDeviceService.unbind` 的 `@Transactional(noRollbackFor = BizException.class)` 改回 `@Transactional`，重新安装 `counseling-service` 并运行 `unbindBizExceptionDoesNotMarkOuterTransactionRollbackOnlyInRealPostgres`：结果 **1 test，0 failures，1 error**，异常为  
  `org.springframework.transaction.UnexpectedRollbackException: Transaction rolled back because it has been marked as rollback-only`。
- 恢复修复后重新 install + 运行全量 5 个 IT 用例通过，证明集成测试真实覆盖了 TOC-UP-032 的缺陷路径（非仅注解反射断言）。

### 2.3 单元测试回归

- 在隔离副本执行后端全量单测 `mvn -o test`（含新 IT 文件但 surefire 按 `**/*IT.java` 排除）：6 模块 **2643 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 530 / service 1380 / api 603 / app 12）。
- 本轮未改 frontend，parent-h5 保持 28 文件 285 测试基线（上一轮已验证，未重跑）。

## 三、限制与未覆盖项

1. **Redis 真实集成未执行**：本机无 `redis-server`/`redis-cli`（其他 Redis 兼容服务也没有），也未启动 Docker（此前确认 daemon 不可用）。因此验证码一次性原子消费 Lua 脚本（TOC-UP-033）、发送冷却原子键（TOC-UP-028）仍只有 Mockito 单测，需在 CI/有 Redis 环境（或获批安装/启动 Redis）补真实验证。
2. **pgvector / 完整 Flyway 未执行**：本机 PostgreSQL 未安装 `vector` 扩展，V24/V30 未执行，也未走 Flyway 管理表路径；本次用直接 psql 按序执行其余 48 个迁移建库。CI/生产使用 PostgreSQL 16 + pgvector 的完整 Flyway 路径仍需 CI 或远程 UAT 复核。
3. **数据库版本差异**：本次为 PostgreSQL 15.17；CI 使用 PostgreSQL 16（pgvector 镜像），生产同类；SQL 语义（UPDATE 行数、NULL 更新、事务代理）预期一致但未在 PG16 实跑。
4. **真实短信/硬件/生产环境未覆盖**，外部阻塞清单不变（见 `reports/toc-commercial-release-push-2026-12-26.md`）；本轮未推送，CI 未触发，新增 IT 需负责人批准推送后在 CI 复核。
5. 本地隔离 PostgreSQL 仅在测试期间启动并已停止删除，无残留进程/数据目录。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `backend/counseling-app/src/test/java/com/mindsafe/TocPostgresIntegrationIT.java` | 新增真实 PostgreSQL + Spring 事务代理集成测试（5 例；仅 `*IT`，surefire 单测不包含，CI `verify`/failsafe 包含） |
| `reports/toc-postgres-integration-2026-12-27.md` | 本报告 |
| `CHANGELOG.md`、`design/05_系统测试指导.md`、`design/BEACON.md`、`design/TASK-TRACKER.md`、`reports/commercial-readiness-2026-12-26.md`、`reports/toc-commercial-release-push-2026-12-26.md`、`reports/toc-release-readiness-2026-12-20.md` | 同步 TOC-INT-001 / DOC-173 记录与基线 |
