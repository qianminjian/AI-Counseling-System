# 推送与生产部署记录：ToC 加密登录修复及 TOC-UP-040~045（2026-12-27，DOC-186 / OPS-REL-002）

> 任务来源：负责人「批准推送并部署修复到生产」（2026-12-27）。
> 范围：将本地领先 `origin/main` 的 11 个提交（`7d1a63e4..9a6eee5d`：TOC-UP-040~045 后端/parent-h5 修复与测试、文档）推送至 `origin/main`，CI 通过后在远程独立项目 `mindsafe`（`/guju/mindsafe`，`mindsafe` 用户）同步后端源码并重建 `backend`、构建上传 `parent-h5`，并做启用加密后的生产 toC 认证定向验证。
> 边界：未改动 `.env`/密钥/数据库 schema/Flyway 迁移；未触碰共享服务器其他项目/容器；未改动 tts/voice/student/teacher/admin 组件；无任何密钥或真实用户明文写入本记录。

## 一、推送与 CI

- 本地 `main` `9a6eee5dd3dcf73a058bee281f9863b259c62907` 推送 `origin/main`：`f9d630c7..9a6eee5d`（11 个提交，fast-forward，非强制推送）。
- GitHub Actions CI run **52093967270**（headSha `9a6eee5d`）**success**：
  - `Backend Build & Test` success：`mvn verify` 全绿，`TocPostgresIntegrationIT` **7/7**、`TocRedisIntegrationIT` **4/4**（CI services：`pgvector/pgvector:pg16` + `redis:7-alpine`），failsafe IT 合计 41 tests 0 failures/0 errors/0 skipped；覆盖率门禁 Overall line 91% / Core service line 90%。
  - `Frontend Build Check (parent-h5 / student-h5 / teacher-web / admin-web)`、`JDK 25 Compile Smoke`、`Dependency Vulnerability Scan`、`Shell Tools Test (scripts)`、`Detect Service Changes` 全部 success。
  - `Python Services Test (tts/voice)`、`Docker Build Smoke (tts/voice)` skipped（本次未改 tts/voice 服务）；`WeCom Notify on Failure` skipped。

## 二、部署前生产只读核查与回滚保护

- 部署前状态：`mindsafe-backend Up 9 hours (healthy)` 镜像 `mindsafe/backend:local`（`72bc1dba8bed`）；`mindsafe-pg`/`mindsafe-redis`/`mindsafe-tts`/`mindsafe-voice` healthy；`.env` `ENCRYPTION_ENABLED=true`、`ENCRYPTION_KEY_VERSION=1`、`SMS_PROVIDER=logging`；远程后端源码无 `encryptDeterministic`（确认运行旧版本）；`/guju` 磁盘 55% 使用（85G 可用）。
- 回滚标签：`docker tag mindsafe/backend:local mindsafe/backend:local-pre-tocenc-20261227`（`sha256:72bc1…`，旧镜像保留）。
- parent-h5 旧 dist 备份：`/guju/mindsafe/backups/rollback-20261227/parent-h5-dist-pre-tocenc.tar.gz`（144,196 B，权限 600）。
- 部署前数据库备份（`BACKUP_VOLUME=mindsafe_dbbackups /guju/mindsafe/deploy/backup.sh`）：`daily/mindsafe_20261227_182328.dump`（173,397 B）+ 周备份副本，`pg_restore --list` 完整性校验通过；staging 文件权限收紧 600、目录 700。

## 三、后端部署（远程构建）

1. 本地 `backend/` 经 tar-over-ssh 同步到 `/guju/mindsafe/backend`（排除 `target/`、`.env*`、`__pycache__`、`.pytest_cache`）；`TocAuthService.java` 远端/本地 md5 一致（`30a5b9c11c981aa324dc18cdc91e73ee`），`encryptDeterministic` 已存在。
2. 远程构建：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend`，日志 `/guju/mindsafe/logs/build-backend-20261227-tocenc.log`，`BUILD_RC=0`；新镜像 `sha256:386b0e227f0b37ade3fe192122c2f238fd8f9069372aa7d020e0d40296024479`（命名 `mindsafe/backend:local`）。
3. 滚动更新：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（`UP_RC=0`）；容器 `healthy`，运行镜像 `sha256:386b0e22…`。
4. 启动日志核对：
   - `字段加密服务初始化: 已启用, activeKeyVersion=1`；
   - `Started MindSafeApplication in 11.135 seconds`；
   - `存量明文加密回填完成: counts={message_summaries=0, counseling_sessions=0, teacher_notes=0, toc_family_accounts=0}, total=0`（2026-12-27 换新库后无存量，符合预期）；
   - 无新增 ERROR（唯一 ERROR 为既有 `[SMS-DEV-ONLY]` 启动警示）。

## 四、parent-h5 构建与上传（隔离副本）

- 隔离构建目录：`mktemp -d /private/tmp/mindsafe-deploy-KpGswh`（realpath 一致、非符号链接）；复制 `frontend/parent-h5` + `frontend/shared`（按 `config/index.ts` 的 `../../shared/src` 别名），77 个符号链接全部为副本内部相对链接（外指 0）；`HOME/XDG_CACHE_HOME/XDG_CONFIG_HOME/XDG_DATA_HOME/TMPDIR/npm_config_cache/npm_config_userconfig` 全部重定向到副本；`npm_config_offline=true`；原树 `frontend/parent-h5/dist` 未触碰（mtime 与 md5 构建前后一致）。
- 构建：`npm run build`（`taro build --type h5`）`BUILD_RC=0`，dist 556K，`index.html` md5 `d8ce6242ea3fe859c33fdabacc213c63`；构建源码 md5 与 git HEAD 一致（`toc-login/index.tsx` `d2bf094c…`、`toc-profiles/index.tsx` `af50b5e7…`）。
- 与生产旧 dist 对比：24 个文件中仅 `chunk/592.js`、`chunk/811.js` 变化（对应本次修改的 toC 登录/档案页）。
- 上传：tar-over-ssh 到 `dist.new`（首次因 macOS tar 附带 `._*` AppleDouble 文件致 md5 不一致 → 清理本轮创建的 `dist.new` 后以 `COPYFILE_DISABLE=1` 重传）；24 个文件远端/本地 md5 全部一致后切换：`dist → dist.bak-20261227-tocenc`，`dist.new → dist`（旧备份保留）。

## 五、部署后验证

1. **外部入口**（`https://yun.gxjugu.com`）：`/parent/`、`/parent/toc/login` HTTP 200；`/api/actuator/health` 401、`/health` 200；`/parent/` 响应含 HSTS、X-Content-Type-Options、X-Frame-Options DENY、Referrer-Policy、Permissions-Policy、CSP 全量安全头。
2. **前端资源**：`/parent/chunk/592.js`、`/parent/chunk/811.js`、`/parent/js/app.js` 远端 md5 与本地一致。
3. **生产 toC 认证定向验证（启用加密场景，合成手机号 `138****9126`）**：
   - `POST /api/v1/toc/auth/send-code` → 200（logging 模式回显验证码）；
   - `POST /api/v1/toc/auth/register` → 200 `code=0`（首次注册成功）；
   - 冷却 60s 后 `send-code` → `POST /api/v1/toc/auth/login` → **200 `code=0` 且返回 token**（本次 P0 修复点：修复前该请求恒返回「账号不存在」）；
   - 冷却 60s 后 `send-code` → `POST /api/v1/toc/auth/register`（同手机号）→ **HTTP 400 `code=10002`「该手机号已注册，请直接登录」**（重复注册被拒）。
   - 库内核验：`tenant_template.toc_family_accounts` 该行 `phone` 前缀 `v1d:`、长度 56、`status=ACTIVE`（确定性密文）。
   - 清理：按账号 ID + `phone LIKE 'v1d:%'` 精确 `DELETE 1`（本次验证合成账号），账号表计数回到 **0**；`toc_child_profiles` 未产生数据；后端最近 15 分钟无新增 ERROR，容器保持 `healthy`。

## 六、回滚素材与路径（未执行回滚）

- 后端：`docker tag mindsafe/backend:local-pre-tocenc-20261227 mindsafe/backend:local && cd /guju/mindsafe/deploy && docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（回滚即回到旧版；注意旧版在 `ENCRYPTION_ENABLED=true` 下存在 toC 登录/重复注册缺陷，仅在修复引入新问题时作为紧急回退）。
- 前端：恢复 `/guju/mindsafe/frontend/parent-h5/dist.bak-20261227-tocenc` 或解压 `backups/rollback-20261227/parent-h5-dist-pre-tocenc.tar.gz`。
- 数据库：`backups/daily/mindsafe_20261227_182328.dump`（部署前快照，完整性已校验；本次部署无 schema 变更）。

## 七、清理与限制

- 本地隔离构建目录 `/private/tmp/mindsafe-deploy-KpGswh` 已删除并确认 **ABSENT**；原树 `frontend/parent-h5/dist` mtime/`index.html` md5 未变；工作区部署期间无源码改动。
- 本次沿用 2026-12-26/27 手动部署链路（tar-over-ssh + 远程 compose build/up + 独立 dist 切换），未使用 `deploy.sh`（避免其全量 nginx/其他组件同步）；未运行完整 `smoke-test.sh`（会向换新后的生产库写入试用账号/会话等合成数据），改为针对本次变更的 toC 认证链路定向验证 + 健康检查；生产数据保持干净基线（`toc_family_accounts=0`）。
- 未执行：完整真实环境 UAT 模拟器（PASS=64 为 2026-12-27 历史记录，当时基于重置前数据库）、密钥轮换演练、外部合规/短信/云安全组事项。
- 外部/硬件阻塞不变：真实短信凭证与模板、法务审定、云安全组/WAF、ESP32-S3 真机与固件 AI 标识/显式 mode、企业主体/备案、离线密钥口令副本与密文介质。

## 八、涉及提交

`7d1a63e4` TOC-UP-040、`bea8df7a` TOC-UP-041、`46bcb7ed` TOC-INT-002、`33dca7e5` TOC-UP-043、`0ccd3dfd` TOC-UP-042、`5e18c61a` TOC-UP-044、`680d55bb` TOC-UP-045 及对应 docs 提交（`54d52369`、`d485ea78`、`c6c86188`、`9a6eee5d`）。
