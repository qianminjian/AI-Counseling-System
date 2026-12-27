# 推送与生产部署记录：家长注册账号接管修复 + parent-h5 提交防重（2026-12-27，DOC-190 / OPS-REL-003）

> 任务来源：负责人「批准推送提交 `90546567`、`0dc54223` 并部署到生产」（2026-12-27）。
> 范围：推送本地提交至 `origin/main` 并等 CI 通过；在远程独立项目 `mindsafe`（`/guju/mindsafe`，`mindsafe` 用户）部署后端 `90546567`（家长注册账号接管漏洞修复 + 并发唯一约束），并一并部署此前已推送但尚未上线的 parent-h5 `0c2d2ce0`（TOC-UP-046/047 提交防重）。
> 边界：未改动 `.env`/密钥、数据库 schema/Flyway 迁移；未触碰共享服务器其他项目/容器；未改 tts/voice/student/teacher/admin 组件；本记录不含任何密钥或真实用户明文。

## 一、推送与 CI

- 本地 `main` `0dc542232dfbd80700543288dc0f96f22dc1983b` 推送 `origin/main`：`7c774969..0dc54223`（2 个提交，fast-forward）。
- GitHub Actions CI run **52102904477**（headSha `0dc54223`）**success**：
  - `Backend Build & Test` success：`mvn verify` 全绿；**`ParentAuthFlowIT` 1/1**、`DataRetentionCleanupIT` 2/2、`TocPostgresIntegrationIT` 7/7、`TocRedisIntegrationIT` 4/4；failsafe IT 合计 **44 tests，0 failures / 0 errors / 0 skipped**；CI PostgreSQL 16 + pgvector 完整 50 迁移；`BUILD SUCCESS`；覆盖率门禁 Overall line 91% / Core service line 90%。
  - `Frontend Build Check (parent-h5 / student-h5 / teacher-web / admin-web)`、`JDK 25 Compile Smoke`、`Dependency Vulnerability Scan`、`Shell Tools Test (scripts)`、`Detect Service Changes` 全部 success；`Python Services Test (tts/voice)`、`Docker Build Smoke (tts/voice)` skipped（未改 tts/voice）；`WeCom Notify on Failure` skipped。

## 二、部署前生产只读核查与回滚保护

- 部署前状态：`mindsafe-backend Up About an hour (healthy)` 镜像 `mindsafe/backend:local`（`386b0e227f0b`，构建自 `9a6eee5d`）；`mindsafe-pg`/`mindsafe-redis`/`mindsafe-tts`/`mindsafe-voice` healthy；`.env` `ENCRYPTION_ENABLED=true`、`ENCRYPTION_KEY_VERSION=1`、`SMS_PROVIDER=logging`；远程 `ParentAuthService.java` 无「请输入原密码」标记（确认运行修复前代码）；`/guju` 磁盘 55%（85G 可用）。
- 回滚标签：`docker tag mindsafe/backend:local mindsafe/backend:local-pre-parentauth-20261227`（`sha256:386b0…`）。
- parent-h5 旧 dist 备份：`/guju/mindsafe/backups/rollback-20261227/parent-h5-dist-pre-parentauth.tar.gz`（144,193 B，权限 600）。
- 部署前 DB 备份：`BACKUP_VOLUME=mindsafe_dbbackups /guju/mindsafe/deploy/backup.sh` → `daily/mindsafe_20261227_194324.dump`（177,821 B）+ 周备份，完整性校验通过；权限收紧 600、目录 700。基线计数：`parent_accounts=0`、`parent_student_links=0`、`users=4`。

## 三、后端部署（远程构建）

1. `backend/` tar-over-ssh 同步到 `/guju/mindsafe/backend`（`COPYFILE_DISABLE=1`，排除 `target/`、`.env*`、`__pycache__`、`.pytest_cache`、`._*`）；`ParentAuthService.java` 远端/本地 md5 一致（`02a38efe6dbd21340294c75baa1be959`）。
2. 远程构建：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend`，日志 `/guju/mindsafe/logs/build-backend-20261227-parentauth.log`，`BUILD_RC=0`；新镜像 `sha256:6850101ecc1814eccd3b826e4ad060da325f09bcbb9aa861c8b2a904e9465b4c`。
3. 滚动更新：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`（`UP_RC=0`）；容器 `healthy`，运行镜像 `sha256:6850101e…`。
4. 启动日志：`字段加密服务初始化: 已启用, activeKeyVersion=1`；`Started MindSafeApplication in 10.745 seconds`；`存量明文加密回填完成 ... total=0`；无新增 ERROR（仅既有 `[SMS-DEV-ONLY]` 启动警示）。

## 四、parent-h5 部署（隔离副本构建）

- 隔离构建目录：`mktemp -d /private/tmp/mindsafe-deploy-oa2UcD`（realpath 一致、非符号链接；77 个符号链接全部相对且指向副本内，外指 0）；`node_modules` APFS clone、`HOME/TMPDIR/XDG/npm` 缓存重定向、`npm_config_offline=true`；原树 `dist`/`coverage` 未触碰。
- 源码核对：`consent/index.tsx` md5 `e403c086…`、`verify/index.tsx` md5 `f1debaa5…`，均与 git HEAD 一致。
- 构建：`npm run build` 退出 0，dist 556K，`index.html` md5 `d8ce6242ea3fe859c33fdabacc213c63`；与生产旧 dist 对比仅 `chunk/205.js`、`chunk/68.js` 变化（对应修改的同意管理/登录注册两页）。
- 上传与切换：`COPYFILE_DISABLE=1` tar-over-ssh 到 `dist.new`，24 个文件远端/本地 md5 全部一致；`dist → dist.bak-20261227-parentauth`（旧备份保留），`dist.new → dist`。

## 五、部署后验证

1. **外部入口**（`https://yun.gxjugu.com`）：`/parent/`、`/parent/toc/login` 200；`/api/actuator/health` 401、`/health` 200；`/parent/` 含 HSTS、X-Content-Type-Options、X-Frame-Options DENY、Referrer-Policy、Permissions-Policy、CSP 全量安全头。
2. **前端资源**：`/parent/chunk/205.js`、`/parent/chunk/68.js`、`/parent/js/app.js` 远端 md5 与本地一致。
3. **后端安全修复定向验证（生产，合成数据）**：在随机租户插入 2 条临时学生用户（带唯一家庭码）→ HTTP 调 `/api/v1/parent/auth/register`：
   - 首次注册（家庭码 A + 随机 11 位手机号 + 密码）→ **200 `code=0`，返回 token 与 1 个孩子**；
   - 同手机号 + 家庭码 B + **错误密码** → **400 `code=10002`「该手机号已注册，请输入原密码；如忘记密码请联系学校重置」**、响应无 `data`（修复点，旧版该请求会 200 并签发既有账号 token）；
   - 同手机号 + 家庭码 B + **原密码** → **200 `code=0`、同一 parentId、2 个孩子**；
   - 库内核验：`parent_accounts=1`、`parent_student_links=2`；随后精确删除临时数据（`DELETE 2` 关联 + `DELETE 1` 账号 + `DELETE 2` 临时用户），基线恢复 **0|0|4**；最近 10 分钟无新增 `audit_logs`；后端无新增 ERROR，容器保持 `healthy`。

## 六、回滚素材（未执行回滚）

- 后端：`docker tag mindsafe/backend:local-pre-parentauth-20261227 mindsafe/backend:local && cd /guju/mindsafe/deploy && docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`。
- 前端：恢复 `/guju/mindsafe/frontend/parent-h5/dist.bak-20261227-parentauth` 或解压 `backups/rollback-20261227/parent-h5-dist-pre-parentauth.tar.gz`。
- 数据库：`backups/daily/mindsafe_20261227_194324.dump`（部署前快照，完整性已校验；本次无 schema 变更）。

## 七、清理与限制

- 本地隔离构建目录 `/private/tmp/mindsafe-deploy-oa2UcD` 已删除并确认 **ABSENT**；原树 `frontend/parent-h5/dist` mtime 与 `index.html` md5 未变。
- 未运行全量 `smoke-test.sh`（避免向生产库写入试用账号/会话）；使用上述针对本次变更的定向验证 + 入口/头部/资源一致性检查。
- 未部署组件：student-h5 / teacher-web / admin-web / tts / voice（本次无变更）；未验证真实浏览器 E2E；外部合规/短信/云安全组/硬件阻塞不变。

## 八、涉及提交

`90546567`（TOC-048 家长注册账号接管修复 + 并发唯一约束 + ParentAuthFlowIT）、`0dc54223`（文档）、`0c2d2ce0`（TOC-UP-046/047 parent-h5 提交防重）、`7c774969`（相关文档）。
