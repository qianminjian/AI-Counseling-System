# OpenAPI 契约快照刷新与验证（2026-12-20，DOC-137 / TOC-UP-009）

> 任务来源：`frontend/student-h5/src/__contract__/openapi.json` 仍为 2026-08 旧快照（121 paths / 93 schemas），缺少后续新增 ToC/设备/家长等端点；使用项目现有工具临时启动本机非生产后端与隔离测试依赖，重新生成并验证快照。
> 范围：更新 `frontend/student-h5/src/__contract__/openapi.json`、补充 `frontend/student-h5/src/test/apiContract.test.ts` 防回退断言、同步任务/设计记录；无后端业务代码改动、无 schema 变更、无生产/真实数据访问、无安装软件/配置凭据、无推送/部署/发布。

## 一、结果摘要

| 项 | 结果 |
|----|------|
| 快照规模 | 旧：121 paths / 93 schemas → 新：**192 paths / 139 schemas**（新增 71 个 path，移除 0 个） |
| ToC 端点覆盖 | 已包含 `GET /api/v1/toc/profiles/{profileId}/assessment`、`GET /api/v1/toc/profiles/{profileId}/assessment/weekly`、ToC 认证/档案/设备/偏好/隐私等全部 `toc` 端点 |
| 设备/家长端点覆盖 | 已包含 `POST /api/v1/device/dialogue/session`、`POST /api/v1/device/report/heartbeat|online|renew|status|voiceprint`、`GET /api/v1/parent/consent/status` 等新增端点 |
| OpenAPI 结构校验 | 199 个 operations；operationId 199 个且全部唯一；缺失 operationId 0；缺失 2xx 响应 0 |
| 真实控制器覆盖验证 | `ContractOpenApiIT` 在隔离临时库环境通过 **5/5**：通过 Spring `RequestMappingHandlerMapping` 校验全部非排除业务端点均出现在 `/api-docs`（真实 `MindSafeApplication` 控制器上下文，非测试替身/桩） |
| 前端测试 | 新增防过期断言先在旧快照 **失败（1 failed / 44 passed）** → 刷新后通过；定向契约测试 **67 passed**；student-h5 全量 **78 files / 976 tests passed**；`tsc --noEmit` 通过 |
| 清理 | 已停止本轮启动的后端与临时 PostgreSQL；端口 18080/55432 释放；临时目录已清理（构建产物清理说明见第四节） |

## 二、环境与隔离边界

- 使用本机已安装/已缓存工具：Homebrew PostgreSQL **15.17**、JDK **25.0.2**（`/opt/homebrew/opt/openjdk/bin/java`，项目 target Java 21，jar 可直接运行）、Maven **3.9.15** 与本地 `~/.m2` 缓存、`frontend/student-h5/node_modules` 本地 vitest/tsc。
- Docker daemon 未运行；本机无 Redis 可执行文件；PostgreSQL 15 无 `pgvector` 扩展（V24 迁移需要 `vector`），因此临时环境使用**隔离目录的临时 PostgreSQL 15 + `spring.flyway.enabled=false`**，不连接任何已有/生产数据库。
- 未使用真实 LLM/语音/短信服务：后端以占位 LLM 配置（`http://127.0.0.1:19999`、`sk-test-placeholder`）、备份模型关闭、定时任务关闭启动；没有调用任何外部付费 API。
- 未登录或连接远程 UAT/生产环境；全部服务仅绑定 `127.0.0.1`。
- **验证性质边界**：本次是“本机非生产后端生成真实控制器 OpenAPI + 隔离临时库下契约测试”，不是生产依赖联调、远程部署验证或上线验收；Flyway/Redis/pgvector/真实 LLM 等依赖未纳入本次验证。

## 三、实际命令与证据

### 3.1 后端 jar 构建（发生在离线补充指令之前，无 `-o`）

实际执行命令：

```bash
mvn -q -f backend/pom.xml -pl counseling-app -am -DskipTests -Dmaven.test.skip=true package
ls -lh backend/counseling-app/target/*.jar
```

实际输出（stdout）：

```text
-rw-r--r--@ 1 minjianq staff 66M Dec 20 22:33 backend/counseling-app/target/counseling-app-0.1.0-SNAPSHOT.jar
```

- **离线说明（如实记录）**：该命令执行于“构建用离线模式”补充指令生效**之前**，且**没有带 `-o`**；未保留该次完整 Maven 日志，因此**无法确认该次构建完全离线或未发生任何依赖元数据/下载请求**。不能仅凭 jar 输出断言其完全离线。
- 后续契约测试使用 `mvn -o`（离线模式，仅使用本地缓存），见 3.4；未安装任何软件或镜像。
- 本次构建前已确认 `backend/counseling-app/target` 无既有 jar（只有 classes）；其它模块 target 目录在构建前未逐一记录是否存在同名 jar（见第四节清理说明）。

### 3.2 启动隔离临时 PostgreSQL

前置端口检查：`lsof -nP -iTCP:18080 -sTCP:LISTEN` 与 `lsof -nP -iTCP:55432 -sTCP:LISTEN` 均为空。实际执行：

```bash
/tmp/mindsafe-openapi-20261220  # 本轮 mktemp 新建的临时目录
/opt/homebrew/opt/postgresql@15/bin/initdb -D /tmp/mindsafe-openapi-20261220/pgdata -U test --auth=trust --encoding=UTF8 --no-locale
/opt/homebrew/opt/postgresql@15/bin/pg_ctl -D /tmp/mindsafe-openapi-20261220/pgdata -l /tmp/mindsafe-openapi-20261220/pg.log -o "-p 55432 -h 127.0.0.1 -k /tmp/mindsafe-openapi-20261220/pgsock" start
/opt/homebrew/opt/postgresql@15/bin/createdb -h 127.0.0.1 -p 55432 -U test openapi_tmp
```

实际输出证据：

```text
server started
PostgreSQL 15.17 (Homebrew) on aarch64-apple-darwin25.2.0 ...
PG_PID=1677
```

### 3.3 启动本机非生产后端并生成快照

实际启动命令（已省略重复的路径/日志重定向，关键参数如下）：

```bash
/opt/homebrew/opt/openjdk/bin/java -jar backend/counseling-app/target/counseling-app-0.1.0-SNAPSHOT.jar \
  --server.port=18080 --server.address=127.0.0.1 \
  --spring.datasource.url=jdbc:postgresql://127.0.0.1:55432/openapi_tmp \
  --spring.datasource.username=test --spring.datasource.password=test \
  --spring.flyway.enabled=false \
  --spring.data.redis.host=127.0.0.1 --spring.data.redis.port=6399 --spring.data.redis.timeout=200ms \
  --spring.ai.openai.api-key=sk-test-placeholder --spring.ai.openai.base-url=http://127.0.0.1:19999 \
  --spring.ai.openai.embedding.api-key=sk-test-placeholder --spring.ai.openai.embedding.base-url=http://127.0.0.1:19999 \
  --mindsafe.llm.backup.enabled=false \
  --mindsafe.security.sla-escalation.scan-cron=- \
  --mindsafe.security.data-retention.cleanup-cron=- \
  --spring.task.scheduling.enabled=false
```

- 首次尝试直接调用 `java` 因当前 Serena shell 未把 Homebrew JDK 放入 PATH 而失败；随后改用现有绝对路径 `/opt/homebrew/opt/openjdk/bin/java` 启动成功（未安装任何软件）。
- 实际输出证据：`API_DOCS_READY after 4s`；后端日志显示 `Starting MindSafeApplication v0.1.0-SNAPSHOT using Java 25.0.2`、`No active profile set, falling back to 1 default profile: "default"`（非 prod，`SecurityConfig.isProd()` 为 false）、`Tomcat started on port 18080`、`springdoc-openapi` 初始化完成。
- Redis：本轮未启动 Redis 服务（本机无 Redis 可执行文件），仅将 `spring.data.redis.host/port` 配置为 `127.0.0.1:6399`；启动前未检查该端口占用状态，也未验证 Redis 连通性（所查看的启动日志片段未见 Redis 连接失败，不推断完整日志）。未连接生产/真实数据。

快照生成实际命令：

```bash
bash scripts/gen-openapi-snapshot.sh http://127.0.0.1:18080 \
  -o /tmp/mindsafe-openapi-20261220/openapi.new.json
```

实际输出与比对证据：

```text
OK: 快照已生成 -> /tmp/mindsafe-openapi-20261220/openapi.new.json (paths=192, schemas=139)
old paths 121 schemas 93
new paths 192 schemas 139
added paths 71 removed paths 0
operations 199 unique operationIds 199 dups 0 missing opId 0 missing 2xx 0
```

新增端点（节选，来自快照 diff）：

```text
/api/v1/toc/auth/login post
/api/v1/toc/auth/register post
/api/v1/toc/auth/send-code post
/api/v1/toc/auth/me get
/api/v1/toc/devices get
/api/v1/toc/devices/{deviceCode}/bind post
/api/v1/toc/devices/{deviceCode}/bind-code post
/api/v1/toc/devices/{deviceCode}/preferences get,put
/api/v1/toc/devices/{deviceCode}/unbind post
/api/v1/toc/privacy get
/api/v1/toc/privacy/data delete
/api/v1/toc/profiles get,post
/api/v1/toc/profiles/{profileId} delete,put
/api/v1/toc/profiles/{profileId}/assessment get
/api/v1/toc/profiles/{profileId}/assessment/weekly get
/api/v1/device/dialogue/session post
/api/v1/device/report/heartbeat post
/api/v1/device/report/online post
/api/v1/device/report/renew post
/api/v1/device/report/status post
/api/v1/device/report/voiceprint post
/api/v1/parent/consent/status get
```

### 3.4 真实控制器端点覆盖验证（离线 `mvn -o`）

实际执行命令（环境变量指向同一隔离临时库；无 Docker/无 Testcontainers）：

```bash
CI_DB_URL='jdbc:postgresql://127.0.0.1:55432/openapi_tmp' \
CI_DB_USERNAME=test CI_DB_PASSWORD=test \
CI_REDIS_HOST=127.0.0.1 CI_REDIS_PORT=6399 \
SPRING_FLYWAY_ENABLED=false SPRING_TASK_SCHEDULING_ENABLED=false \
mvn -o -f backend/pom.xml -pl counseling-app -am \
  -Dtest=ContractOpenApiIT -Dsurefire.failIfNoSpecifiedTests=false test
```

实际输出证据：

```text
Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 4.311 s -- in com.mindsafe.ContractOpenApiIT
BUILD SUCCESS
```

- 该命令明确使用 `-o`（Maven 离线模式），仅使用本地 `~/.m2` 缓存，未下载依赖。
- `ContractOpenApiIT` 注入真实 `MindSafeApplication` 上下文与 `RequestMappingHandlerMapping`，逐项断言全部非排除业务端点及其 HTTP 方法均出现在 `/api-docs`，并校验每个端点包含 2xx 响应、operationId 唯一、schemas 数量 ≥10；测试源码无测试替身/假控制器。该结果与 3.3 快照由同一套当前源码生成的端点集合相互印证。
- 测试使用临时 PostgreSQL，但显式关闭 Flyway（原 V24 在本机 PG15 缺 `pgvector` 无法执行）；因此不覆盖数据库迁移/表结构/Redis/真实 LLM/语音/短信链路，**不能作为生产依赖联调或上线验证**。

### 3.5 前端契约测试与防过期回归

1. 先在 `frontend/student-h5/src/test/apiContract.test.ts` 增加用例 `ToC 与设备关键端点已纳入快照（防止快照过期漏 ToC）`，对旧快照运行：
   - `./node_modules/.bin/vitest run src/test/apiContract.test.ts` → **1 failed | 44 passed**，失败信息：`快照缺少 /api/v1/toc/profiles/{profileId}/assessment 的 get`（证明测试可拦截旧快照）。
2. 将 3.3 生成的快照复制到 `frontend/student-h5/src/__contract__/openapi.json` 后重新运行：
   - 定向：`./node_modules/.bin/vitest run src/test/apiContract.test.ts src/test/schemaValidator.test.ts` → **2 files / 67 tests passed**；
   - 全量：`./node_modules/.bin/vitest run` → **78 files / 976 tests passed**；
   - 类型检查：`./node_modules/.bin/tsc --noEmit` → 通过。
- 使用项目本地 `node_modules` 二进制，无 `npm install`、无网络下载。

## 四、清理与范围控制

- 停止本轮启动的后端进程（PID 2043，命令行确认为本轮 `counseling-app-0.1.0-SNAPSHOT.jar` 启动命令）与临时 PostgreSQL（`pg_ctl stop -m fast`，PID 1677）。
- 清理后端口检查：`18080 free`、`55432 free`；`ps` 检查无 `mindsafe-openapi-20261220` / `counseling-app-0.1.0-SNAPSHOT.jar` 残留进程。
- 删除本轮创建的临时目录 `/tmp/mindsafe-openapi-20261220`（包含临时 pgdata、日志与临时快照文件）。
- **构建产物清理说明（如实记录）**：同时删除了 6 个 `backend/*/target/*0.1.0-SNAPSHOT.jar`（mtime 均为本轮 package 生成的 22:33）。其中 `backend/counseling-app/target` 在构建前已确认无 jar；其余 5 个模块的 target 目录在构建前未逐一记录是否已有同名 jar，因此不能完全排除其覆盖过本轮之前产生的同名 gitignore 构建产物。未删除任何其他文件/目录，未改动任何受 git 跟踪的非任务文件。后续仅停止/清理能确认本轮创建的资源。
- 本次未连接或修改生产环境、远程 UAT、真实数据；未安装软件、未配置凭据、未推送、未部署、未发布。

## 五、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/student-h5/src/__contract__/openapi.json` | 重新生成（192 paths / 139 schemas；+71 paths / -0） |
| `frontend/student-h5/src/test/apiContract.test.ts` | 增加 ToC/设备/家长关键端点防过期断言（红→绿验证） |
| `reports/openapi-snapshot-refresh-2026-12-20.md` | 本报告 |
| `design/TASK-TRACKER.md` | 登记 TOC-UP-009 / DOC-137 完成 |
| `design/BEACON.md` | 同步 OpenAPI 快照刷新状态与阻塞项 |
| `design/05_系统测试指导.md` | 更新快照规模台账（121/93 → 192/139） |
| `reports/toc-parent-trends-weekly-2026-12-20.md` | OpenAPI 快照阻塞项标记已解决 |
| `reports/toc-release-readiness-2026-12-20.md` | 拆分备份卷与 OpenAPI 快照行，标记快照已刷新 |
| `reports/toc-full-flow-2026-12-19.md` | 补充历史旧快照项已解决说明 |
| `CHANGELOG.md` | 登记契约快照刷新与文档同步 |

## 六、剩余阻塞（非本次范围，未变化）

- 阿里云短信真实凭证/专用模板/法务口径（红线 #7）；
- `ENCRYPTION_ENABLED=false` 正式商用前加密评估（红线 #2/#3）；
- 硬件终端真机验证 HW-008/009/012（待连接 ESP32-S3）；
- 远程备份卷 `deploy_dbbackups` 运维处理；
- 设备首次上线信任边界设计议题；
- 固件 P1（显式 mode 入口/OTA/唤醒等）。
