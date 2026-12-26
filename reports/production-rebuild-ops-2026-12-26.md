# 生产环境技术复建、备份/恢复演练、安全加固与真实环境 UAT 复测记录（2026-12-26，DOC-159 / OPS-PROD-001）

> 任务来源：负责人 2026-12-26 指令「生产环境复建/发布审批与密钥、备份卷/cron/恢复演练、安全加固、真实环境 UAT 复测；执行这个，其他的几个都先放放。」
> 执行范围与限制：仅在既有远程服务器独立项目 `mindsafe`（`116.8.109.229`，`/guju/mindsafe`，`mindsafe` 用户 SSH 密钥登录）上执行技术复建/运维加固/UAT 复测；未改动共享服务器其他站点/容器；未修改 `.env`/任何密钥值；未改变 `SMS_PROVIDER=logging`、`ENCRYPTION_ENABLED=false`、`WECOM_*`、`MINDSAFE_DEVICE_SIGNATURE_MODE=OFF` 等由负责人明确延后的配置；无 root 权限（`sudo -n` 要求密码），无阿里云控制台凭据，root/云侧事项登记为阻塞；不构成正式商用发布批准。
> 本地隔离：parent-h5 构建在 `mktemp -d /private/tmp/mindsafe-deploy-build-XXXXXX` 完成（77 符号链接全部内部、外指 0），完成后删除并确认 ABSENT；本记录不含任何密钥/令牌/真实用户数据明文。

## 一、执行前状态（只读探查）

- 服务器 `116.8.109.229`（hostname `ecs-67c0-0424387`），`mindsafe` 用户可用，`sudo -n` 需要密码（不可提权）；共享服务器运行多个其他项目容器（gitea/dify/yimioa/dameng/kingbase/mysql/redis 等），**不得触碰**。
- `/guju/mindsafe` 运行独立 compose 项目 `mindsafe`（`docker-compose.prod.yml`）：`mindsafe-pg`/`mindsafe-redis`/`mindsafe-backend`/`mindsafe-tts`/`mindsafe-voice` 均 healthy；仅 `mindsafe-backend` 绑定 `127.0.0.1:18082->8080`，pg/redis/tts/voice 无宿主端口暴露；前端仅有 `parent-h5`（Dec 19 构建，旧版）；无 cron；备份卷存在 `mindsafe_dbbackups` 与历史遗留 `deploy_dbbackups`（未复用/未删除遗留卷）。
- `.env`：`600 mindsafe:mindsafe`；核心键 `JWT_SECRET`/`DB_PASSWORD`/`REDIS_PASSWORD`/`LLM_PRIMARY_API_KEY`/`LLM_PRIMARY_BASE_URL`/`LLM_PRIMARY_MODEL`/`DASHSCOPE_API_KEY`/`ENCRYPTION_KEY` 均 PRESENT（不打印值）；`MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE`、`MINDSAFE_SMS_LOGGING_ECHO_CODE`、`REMOTE_BACKUP_HOST`、`BACKUP_VOLUME` 未在 `.env` 设置；`ENCRYPTION_ENABLED=false`、`SMS_PROVIDER=logging`、`MINDSAFE_DEVICE_SIGNATURE_MODE=OFF`、`WECOM_*` 为空。
- 数据库（UAT 合成数据）：执行前 `users=4`、`tenants=3`、`toc_family_accounts=31`、`toc_child_profiles=0`、`counseling_sessions=0`。
- 证书：Let's Encrypt `yun.gxjugu.com`，notBefore 2026-12-24 06:42:57 GMT / notAfter 2027-03-24 06:42:56 GMT；`nginx` 启用 TLSv1.2/TLSv1.3；`/parent/` 现有 CSP，缺少 HSTS/X-Content-Type-Options/X-Frame-Options/Referrer-Policy（位置级 `add_header` 覆盖了 server 级继承，需修改 root 拥有的 `/etc/nginx/programs/mindsafe.conf`）。

## 二、生产环境技术复建与发布准备（已执行）

1. **执行前回滚保护**（未删除任何既有资产）：
   - 数据库初始备份：`/guju/mindsafe/backups/daily/mindsafe_20261226_214433.dump`（见 §三）。
   - 旧 backend 镜像保留 tag：`mindsafe/backend:local-pre-toc-20261226`（旧镜像 ID `376483cd8785`；当前新镜像 `sha256:39f10df461e8caea72e2de04f5f0f35bd92d56d18a358c5731d5abf1753e77c7`）。
   - 旧 parent-h5 dist 备份：`/guju/mindsafe/frontend/parent-h5/dist.bak-20261226` 与 `/guju/mindsafe/backups/rollback-20261226/parent-h5-dist.tar.gz`（137K，目录 700）。
2. **最新代码同步（本地工作树 `2b5039f1`）**：
   - 手动 tar-over-ssh 同步 `backend/`（排除 `target`/`.env*`/`__pycache__`/`.pytest_cache`）与 `tests/e2e/{smoke-test.sh,toc-device-sim.py}` 到 `/guju/mindsafe`（共享服务器不使用 `deploy.sh` 的全量 `sync_host_nginx` 覆盖；未做 `git push`）。
   - `docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend` 成功（日志 `/guju/mindsafe/logs/build-backend-20261226.log`，`BUILD_RC=0`；镜像包含 TOC-UP-015/021 等最新后端修复）。
   - `docker compose ... up -d --no-build backend` 重建 backend 成功（`UP_RC=0`），容器 healthy；启动日志确认 Flyway 验证 50 个迁移、schema 版本 50 up to date（无 schema 变更）；`mindsafe-backend` 监听 `127.0.0.1:18082`。
3. **parent-h5 最新构建上传**：
   - 本地隔离构建 `tsc --noEmit` 退出 0、`taro build --type h5` 退出 0（1 既有体积 warning）。
   - 上传到远程新目录并切换为 `/guju/mindsafe/frontend/parent-h5/dist`；远端 `index.html` md5 `d8ce6242ea3fe859c33fdabacc213c63` 与本地一致；外部 `https://yun.gxjugu.com/parent/` 与 `/parent/toc/login` 返回 200。
4. **密钥检查（只检查存在性/权限，不读取/不修改值）**：
   - 核心生产键均 PRESENT，`.env` 600；未轮换密钥、未改 `.env`；`ENCRYPTION_ENABLED=false`、`SMS_PROVIDER=logging` 等仍按负责人指示保持延后，未虚报已启用。
   - 说明：正式发布审批/对外商用仍为负责人/法务职责；本次仅完成技术复建与验证。当前数据库含 UAT 合成测试残留（§五），正式对外前需负责人批准清理/换新库。

## 三、备份卷、cron 与恢复演练（已执行）

1. **备份卷固定**：显式使用 `mindsafe_dbbackups`（未使用/未改动遗留 `deploy_dbbackups`）。
2. **手动备份**：`BACKUP_VOLUME=mindsafe_dbbackups ./deploy/backup.sh` 成功（`BACKUP_RC=0`）：
   - 备份文件：`daily/mindsafe_20261226_214433.dump`（703K volume / 719,023 字节 staging；staging 文件 `-rw-------` mindsafe）；
   - `pg_dump --format=custom --compress=9` 完成，`pg_restore --list` 完整性校验通过。
3. **cron 安装**（mindsafe 用户；系统 crond 运行中）：
   ```cron
   0 2 * * * umask 077; BACKUP_VOLUME=mindsafe_dbbackups /guju/mindsafe/deploy/backup.sh >> /guju/mindsafe/logs/backup.log 2>&1
   ```
   - `crontab -l` 已确认；未安装 root crontab；`REMOTE_BACKUP_HOST` 未配置（异地备份保留为外部阻塞）。
4. **恢复演练（隔离临时库，未触碰线上库/未停线上服务）**：
   - 使用 `pgvector/pgvector:pg16` 启动临时容器 `mindsafe-restore-drill-20261226`（`--network none`，临时卷 `mindsafe_restore_drill_20261226`，挂载 `mindsafe_dbbackups:/backups:ro`）。
   - 将 `daily/mindsafe_20261226_214433.dump` 恢复到临时库 `mindsafe_drill`：`pg_restore --no-owner --no-privileges --exit-on-error` 退出 0。
   - 恢复后计数与演练时线上一致：`users=4`、`tenants=3`、`toc_accounts=31`、`sessions=0`。
   - 演练临时容器与临时卷已删除并确认 `CONTAINER_REMOVED`/`VOLUME_REMOVED`；线上 `mindsafe-pg` 未重启/数据未改。

## 四、安全加固执行与检查

### 已执行（低风险、无 root）
- 权限收紧：`/guju/mindsafe/logs` 775→700，`/guju/mindsafe/backups` 700，`/guju/mindsafe/backups/daily` 700，staging 备份文件 600；`.env` 600、`deploy/cache` 700 确认；备份 cron 使用 `umask 077`。
- 备份卷显式绑定 `mindsafe_dbbackups`，避免误写遗留卷；截断/损坏校验 fail-fast 沿用。
- 外部验证：`http://yun.gxjugu.com/parent/` → HTTPS 200；`/api/actuator/health`、`/api/actuator/env`、`/api/actuator/prometheus`、`/api/v3/api-docs`、`/api/swagger-ui.html` 外部均 401；`/api/` 响应含 `Strict-Transport-Security: max-age=31536000; includeSubDomains`、CSP、`X-Content-Type-Options: nosniff`、`X-Frame-Options: DENY`；证书有效期至 2027-03-24；nginx `ssl_protocols TLSv1.2 TLSv1.3`。
- 容器暴露面确认：`mindsafe-backend` 仅 `127.0.0.1:18082->8080`；`mindsafe-pg`/`mindsafe-redis`/`mindsafe-tts`/`mindsafe-voice` 无宿主端口发布。

### 未能执行（需 root 或云控制台，已记录阻塞）
| 项 | 现状/原因 | 建议下一步（需授权/凭据） |
|----|-----------|---------------------------|
| `/parent/` 安全响应头补全（HSTS/X-Content-Type-Options/X-Frame-Options/Referrer-Policy） | 现有 location 仅 `add_header Content-Security-Policy`，nginx 继承规则导致 server 级 `security-rules`/`ssl-common` 的其他头不生效；`/etc/nginx/programs/mindsafe.conf` 为 root 所有，`sudo -n` 需密码无法修改 | 由 root 在 `/parent/` 与 `/api/` location 内（或统一 include）添加 `Strict-Transport-Security`、`X-Content-Type-Options nosniff`、`X-Frame-Options DENY`、`Referrer-Policy`，执行 `nginx -t && nginx -s reload`（修改前备份） |
| 云安全组/防火墙/WAF/主机安全加固 | 无阿里云控制台/API 凭据；共享服务器 root 权限不可得；无法检查/修改 `/etc/ssh/sshd_config`（Permission denied） | 负责人/运维在阿里云控制台限制 22 来源 IP、确认仅 80/443 对外、评估 WAF/云安全中心；root 侧核查 SSH 配置/防火墙并留档 |
| 全量生产站点 nginx 路由（student-h5/teacher-web/admin-web/bigscreen） | 当前 `/etc/nginx/programs/mindsafe.conf` 仅 `/api/`+`/parent/`；旧生产路由备份在 `mindsafe.conf.bak-20261219`，恢复/更新需 root；本次按 ToC 范围未构建上传其余前端 | 若需完整生产站点，负责人授权 root 变更 nginx 并构建/上传全部四端 dist（需回归验证） |
| `MINDSAFE_DEVICE_SIGNATURE_MODE=OFF` | 固件签名侧未就绪（`DeviceSecurityService` 注：固件对接后切 ENFORCE）；直接改 ENFORCE 会拒绝未签名设备请求 | 固件/硬件联调完成后切 `LOG` 观察再切 `ENFORCE` |
| 应用默认安全配置告警 | backend 启动日志出现 Spring `UserDetailsServiceAutoConfiguration` 生成默认安全密码 WARN（既有基线；外部 actuator 实测 401） | 安全评审确认自定义 SecurityConfig/JWT 过滤链下默认用户不生效或显式禁用默认用户 |
| 异地备份 | `REMOTE_BACKUP_HOST` 未配置 | 负责人提供异地备份主机/密钥后配置并验证 rsync（本脚本已支持） |

## 五、真实环境 UAT 复测（已执行）

- **冒烟测试**（远程服务器 `http://localhost:18082`）：`tests/e2e/smoke-test.sh` **32/32 通过**（`SMOKE_RC=0`；教师/管理员链路因未提供凭据按脚本约定跳过，非失败）。
- **真实环境设备全流程模拟器**（本地执行，对 `https://yun.gxjugu.com`）：
  ```text
  /opt/homebrew/bin/python3 tests/e2e/toc-device-sim.py --base-url https://yun.gxjugu.com --wav tmp/toc-probe-16k.wav
  == 结果：PASS=64 FAIL=0 ==
  ```
  覆盖：家长注册/双 token、档案边界 400、设备上线/绑定/偏好、多孩 config/pull、跨家庭拒绝、真实 WAV `voice/analyze`、真实 LLM 回复 SSE、TTS 200/204、成长观察与周报（含跨家庭拒绝）、RED 硬短路与家长泛化预警、HMAC 续期防重放与旧 token 失效、隐私删除后账号/令牌/设备/偏好清理；测试数据由模拟器自清理（账号置 DISABLED）。
- 复测后数据计数：`toc_family_accounts` 33 全部 DISABLED、`toc_child_profiles=0`、`users=6`（合成测试残留；正式对外前需负责人批准换新库/清理）。
- 结论：最新代码与前端已在当前远程独立项目 `mindsafe` 部署并通过真实环境 UAT 复测；但**正式商用发布仍受外部合规/凭据/加密启用/硬件/正式审批门禁约束，不能据此宣称已可对外正式商用**。

## 六、回滚路径（保留素材，本记录未执行回滚）

- 后端回滚：`docker tag mindsafe/backend:local-pre-toc-20261226 mindsafe/backend:local && cd /guju/mindsafe/deploy && docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`。
- 前端回滚：恢复 `/guju/mindsafe/frontend/parent-h5/dist.bak-20261226`（或解压 `backups/rollback-20261226/parent-h5-dist.tar.gz`）。
- 数据库回滚/恢复：使用 `daily/mindsafe_20261226_214433.dump`（经审批后在低峰使用 `restore.sh`；本次仅隔离演练，未覆盖线上库）。

## 七、变更/清理清单

| 位置 | 变更 |
|------|------|
| 远程 `/guju/mindsafe/backend`、`tests/e2e` | 同步本地最新代码（`2b5039f1`）；backend 镜像重建并重启 healthy |
| 远程 `/guju/mindsafe/frontend/parent-h5` | 切换最新 dist，旧 dist 保留 `dist.bak-20261226`；备份 tar 保留 |
| 远程 `/guju/mindsafe/backups`、`logs` | 权限 700；新增 staging 备份与 rollback 备份目录/文件（保留用于回滚/演练） |
| 远程 mindsafe 用户 crontab | 新增每日 02:00 备份任务（含 `umask 077` + `BACKUP_VOLUME=mindsafe_dbbackups`） |
| 远程临时资源 | 恢复演练临时容器/卷已删除；未触碰其他站点/遗留 `deploy_dbbackups`/`deploy_*` 卷 |
| 本地构建临时目录 | `/private/tmp/mindsafe-deploy-build-Tq7NOo`（535M，77 符号链接内部）已删除确认 ABSENT |
| 本报告 | `reports/production-rebuild-ops-2026-12-26.md`（DOC-159 / OPS-PROD-001） |

## 八、仍未完成的阻塞（需负责人/外部）

1. root 权限事项：nginx `/parent/` 安全头与全量生产路由、SSH/防火墙等主机加固；阿里云控制台事项：安全组/WAF/云安全中心。
2. 正式发布审批/合规决策：SMS 真实通道与模板、法务审定 ToC 口径/AI 标识、COMP-008 加密启用、企业主体/备案（用户明确先放放）。
3. 硬件真机与信任边界（doing/100/101）。
4. 生产数据清洁：当前 DB 含 33 个 DISABLED 合成测试账号与 6 个 users（UAT 残留），正式对外前需负责人批准重建/清理数据库（涉及数据删除/迁移）；完整生产四端前端与 nginx 路由需 root + 全量构建上传。
5. 异地备份：`REMOTE_BACKUP_HOST` 未配置。
