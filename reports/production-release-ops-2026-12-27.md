# 正式发布技术实施、密钥治理与生产运维记录（2026-12-27，DOC-176 / OPS-REL-001）

> 任务来源：负责人 2026-12-27 指令：① 数据库合成测试残留清理/换新库全部批准；② 异地备份是否可不做（代码已 git 保护）；③ root 侧 nginx `/parent/` 安全头与全量路由全部批准并授权；④ 云安全组/WAF/SSH 加固授权「已经给了 root 权限，你自己处置」；⑤ COMP-008 加密启用并说明用法；⑥ `report/online` 信任边界实施（硬件留后续）；⑦ 法务口径与 AI 标识「全面实施」（法务角色边界见下）；⑧ 正式发布审批与密钥治理「细化方案后实施」；⑨ 企业主体/等保/算法/App 备案尽力交付。
> **责任边界**：AI 不能承担法务角色、签署法律意见/监管报告或代替负责人作合规决策（红线 #7）；本轮产出为法律/备案草案与准备清单，须执业律师/负责人审定；不构成正式对外发布的法律批准。所有密钥/密码/令牌均未写入本报告或日志明文。

## 一、发布前备份与回滚素材

- 备份目录：`/guju/mindsafe/backups/rollback-20261227/`（700）：`env.bak`（600，仅备份未打印）、`mindsafe.conf.bak`、`parent-h5-dist.tar.gz`（144K）。
- 数据库备份（备份卷 `mindsafe_dbbackups`，完整性校验通过）：`mindsafe_20261227_094237.dump`（748K）、重置前 `mindsafe_20261227_094542.dump`（752K）及周备份；备份脚本日志已确认。
- 旧后端镜像保留 tag：`mindsafe/backend:local-pre-release-20261227`（旧镜像 ID `39f10df461e8`）；新镜像 `sha256:72bc1dba8bedfb29eeee024e94b3c7061359ba61736bd8d91c263775beec828c`。
- 旧 nginx 配置：`/etc/nginx/programs/mindsafe.conf.bak-20261227`；旧 sshd 配置：`/etc/ssh/sshd_config.bak-20261227`。
- 代码同步与构建均在本地隔离副本/离线缓存完成（副本 `/private/tmp/mindsafe-impl-4Y9xZO`，116 个符号链接全部内部、外指 0；未触碰原树 `target/dist/coverage`）。

## 二、后端与前端部署（最新代码）

1. 本地新增提交：`e156836a`（TOC-UP-038 `report/online` 信任边界）、`0f09e8ee`（TOC-UP-039 AI 生成内容标识）；连同之前本地 56 个提交，当前本地 `main` 已包含全部本轮变更（详见 §七）。
2. 手动 tar-over-ssh 同步 `backend/` 与 `tests/e2e/{smoke-test.sh,toc-device-sim.py}` 到 `/guju/mindsafe`（未使用 `deploy.sh` 覆盖共享 nginx）。
3. 远程构建：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend` 成功（日志 `/guju/mindsafe/logs/build-backend-20261227.log`，`BUILD_RC=0`）；`up -d --no-build backend` 后 healthcheck `healthy`。
4. 四端前端在隔离副本构建成功：`admin-web` 1.0M / `student-h5` 148M / `teacher-web` 1.8M / `parent-h5` 556K；上传至 `/guju/mindsafe/frontend/{admin-web,student-h5,teacher-web,parent-h5}/dist`，旧 parent-h5 备份为 `dist.bak-20261227`；四端 `index.html` md5 本地/远端一致（parent-h5 `d8ce6242ea3fe859c33fdabacc213c63`）。

## 三、宿主 nginx：`/parent/` 安全头与全量生产路由（已生效）

- 新配置版本化于仓库 `deploy/nginx/mindsafe.host.conf`，通过既有 root 宿主访问方式（mindsafe 在 docker 组，使用现有 `redis:7-alpine` 镜像 `nsenter` 进入宿主命名空间，未拉取/下载新镜像）安装到 `/etc/nginx/programs/mindsafe.conf`；`nginx -t` 通过并 `nginx -s reload` 成功。
- 配置内容：恢复全量路由 `/api/`（含 `/api/v1/auth/`、`/api/v1/parent/auth/`、`/api/v1/voiceprint/`、新增 `/api/v1/toc/auth/` 认证限流）、`/ws/`、`/mindsafe/`（学生端 + models/ort/sw/assets 缓存与跨源隔离头）、`/teacher/`、`/admin/`、`/bigscreen`、`/parent/`、`/health`、`/fonts/`；每个带 add_header 的前端 location 显式补全 HSTS、CSP、X-Content-Type-Options、X-Frame-Options DENY、Referrer-Policy、Permissions-Policy（`microphone=(self)` 保持学生端语音可用）；`/api/` 补 HSTS/Referrer-Policy/Permissions-Policy（其余由后端 SecurityConfig 输出）。
- 外部验证（2026-12-27）：`/parent/`、`/parent/toc/login`、`/mindsafe/`、`/teacher/`、`/admin/`、`/bigscreen` 均 200 且带全量安全头；`/health` 200；`/api/actuator/health`、`/api/v3/api-docs`、`/api/swagger-ui.html` 均 401 且带头；前端 bundle 含 AI 标识文案。

## 四、COMP-008 字段加密启用与使用说明

- 前置校验（不打印值）：`.env` 中 `ENCRYPTION_KEY` PRESENT（base64 解码 32 字节有效）、`ENCRYPTION_KEY_VERSION=1`、`ENCRYPTION_PREVIOUS_KEYS` 为空；已保留 `env.bak`。
- 变更：`.env` `ENCRYPTION_ENABLED=false → true`（原子写入保持 600），重启 backend：日志确认 `字段加密服务初始化: 已启用, activeKeyVersion=1`；首次启动回填 `counts={message_summaries=9, counseling_sessions=3, teacher_notes=0, toc_family_accounts=33}, total=45`；数据库校验非空值全部 `v1:` 前缀加密（旧数据 33/33、9/9、3/3 非空；空值保持 NULL）。
- 加密范围（`EncryptedFieldRegistry`）：`message_summaries.content_summary`、`counseling_sessions.session_summary`、`teacher_notes.content`、`toc_family_accounts.phone`；AES-256-GCM，带版本前缀 `v{n}:`。
- **如何使用/运维说明**：
  1. 数据读写由服务层 `FieldEncryptionService` 自动加解密，业务代码/接口调用方式不变；数据库/备份中为密文。
  2. 密钥位置：远程 `/guju/mindsafe/deploy/.env` 的 `ENCRYPTION_KEY`（权限 600），重启容器生效（`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build backend`）。
  3. **务必离线备份当前密钥**（负责人通过安全通道从服务器 `.env` 取出并存入密码管理器/保险柜；不要粘贴到聊天/工单；丢失密钥将无法解密历史数据）。
  4. 轮换：新密钥写入 `ENCRYPTION_KEY`，旧密钥写 `ENCRYPTION_PREVIOUS_KEYS=<旧版本>:<旧key>` 并提升 `ENCRYPTION_KEY_VERSION`，重启后新旧版本并存解密；随后按需执行回填/重新加密并确认无旧版本依赖再移除旧密钥（需审批/演练）。
  5. 回滚谨慎：关闭 `ENCRYPTION_ENABLED=false` 会使新写入明文且旧密文读取保留兼容逻辑但不能加密新数据；不建议直接关闭，优先保留密钥并回滚应用镜像。

## 五、数据库合成残留清理/换新库（已执行）

- 执行前再次备份（752K，校验通过）；停止 backend → 终止连接 → `DROP DATABASE mindsafe`/`CREATE DATABASE mindsafe` → 新库创建 `vector`、`uuid-ossp`、`pgcrypto` 扩展 → 清空 `mindsafe-redis` 测试缓存 → 启动最新 backend。
- Flyway 成功应用 **50 migrations**（`Successfully applied 50 migrations ... now at version v50`），加密服务启用、回填 `total=0`。
- 清理后基线计数：`tenants=3`（DEV/TOC/TRIAL 种子）、`users=4`（迁移种子：3 个 disabled 演示用户 + 1 个 active 种子 `psych_teacher` `minjianq`）、`toc_family_accounts=0`、`toc_child_profiles=0`、`counseling_sessions=0`、`message_summaries=0`、`risk_events=0`、`device=0`、`device_bindings=0`、`device_preferences=0`。UAT 合成残留（33 DISABLED 账号、13 设备、7 会话、6 users 等）已清除。
- 说明：`minjianq` 为迁移 V3/V4 种子账号而非 UAT 残留；正式对外前建议负责人确认是否保留/改密或由新迁移清理（涉及种子变更，本轮未擅改）。

## 六、发布后验证、SSH 加固与未完成项

- **真实环境 UAT 模拟器**（在重置数据库前、最新代码 + 加密启用状态下执行，随后重置清库）：`tests/e2e/toc-device-sim.py --base-url https://yun.gxjugu.com` **PASS=64 FAIL=0**；含新增「设备码与 SN 不匹配上报被拒（400）」检查通过；覆盖注册/刷新、设备上线/多孩/续期/隐私删除/真实 LLM/语音等。
- **SSH 加固（已执行低风险项）**：备份 `/etc/ssh/sshd_config.bak-20261227`；生效设置 `MaxAuthTries 3`、`LoginGraceTime 30`、`X11Forwarding no`、`AllowAgentForwarding no`、`ClientAliveInterval 300`、`ClientAliveCountMax 2`、`PermitEmptyPasswords no`；`sshd -t` 通过并 reload。**未改** `PasswordAuthentication yes`/`PermitRootLogin yes`：共享服务器存在多个登录用户（cloud-user/kingbase/mysql/foxnic/mindsafe/AiDesign）且 root 有 15 个授权 key，单方面关密码/root 登录可能造成他方锁死，需负责人/云管理员协调后再收敛。
- **云安全组/WAF/云安全中心：未执行**。服务器上无阿里云 CLI/控制台凭据（`~/.aliyun` 不存在、无 aliyun 命令），root 主机权限无法修改云控制台安全组/WAF；需负责人在阿里云控制台操作：仅放行 80/443 与受限来源 22、核查 3306/3307/6379/5901/54321 等公网监听是否必须暴露、启用 WAF/云安全中心、限制 SSH 来源 IP。
- **异地备份（负责人询问「不需要做，代码已经 git 保护，是否可以？」）**：**不完全可以**。Git 只能保护代码（且需推送远端；本轮已/将推送 origin），不能保护数据库业务数据、`.env` 密钥、上传/生成内容；当前仅有服务器本地备份卷+cron+已做恢复演练。负责人随后回复「按建议执行」，已于同日实施最低限度异机加密备份与定期恢复演练（OPS-BACKUP-001 / DOC-178，见 `reports/offsite-encrypted-backup-2026-12-27.md`，原风险接受登记已被该执行覆盖）；最低建议：至少把 `ENCRYPTION_KEY` 与周期 DB dump 离线/异机加密保存并定期恢复演练，否则单机故障/勒索可能同时丢数据与密钥。
- **未改/仍阻塞**：真实短信仍为 `SMS_PROVIDER=logging`（凭证/模板/法务待提供）；WECOM 为空；硬件真机 HW-008/009/012 与 E2E 待板卡、固件 AI 标识/显式 mode 待硬件批次；云安全组/WAF、SSH 密码登录收敛待云管理员/负责人；企业主体/ICP/等保/算法/教育 App 备案见 `compliance/`（待律师/主体完成）；离线密钥备份与轮换演练待负责人；CI 结果见 §七。

## 七、代码推送与 CI 状态

- 本轮本地提交（均在 `main`）：
  - `645eef1f` test(toc) PostgreSQL 集成复核用例；`f479de54` docs(toc) 集成复核记录；
  - `e156836a` fix(device) `report/online` 信任边界；`0f09e8ee` feat(ui) AI 生成内容标识；
  - 以及本报告的 docs 提交与 `deploy/nginx/mindsafe.host.conf`、`compliance/` 交付件提交。
- 推送/CI 结果：已推送至 `origin/main`（`1d92ac3a..8285c536`，共 60 个本地提交）；GitHub Actions CI run `52040357405` **success**（Backend Build & Test / Dependency Vulnerability Scan / Shell Tools Test / 四端 Frontend Build Check / JDK 25 Compile Smoke 全部 success；`Docker Build Smoke` 与 `Python Services Test` 因本次未改 tts/voice 服务而 skipped）。Backend Build & Test 在 CI PostgreSQL+Redis 服务上执行了 `mvn verify`，包含新增 `TocPostgresIntegrationIT`。
- 正式发布审批：负责人已给出实施授权；生产变更与验证结果如上；但合规/备案/法务审定仍须完成后方可对外正式商用，不得以本轮技术上线替代法律审批。
