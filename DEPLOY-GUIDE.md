# MindSafe 云部署 + CI/CD 方案

> 目标：本机内存不够，将构建和运行全部转移到云端，通过 GitHub Actions 实现自动化发布。

---

## 一、服务器选型

### 推荐：阿里云 ECS 经济型 e 实例

| 资源 | 配额 |
|------|------|
| CPU | 2 vCPU |
| 内存 | 2GB（推荐 4GB） |
| 磁盘 | 40GB ESSD |
| 带宽 | 3Mbps 固定带宽 |
| 公网 IP | 1 个固定 IPv4 |
| 费用 | **99元/年**（新用户首购）|

注册地址：https://www.aliyun.com （支付宝实名认证即可，无需信用卡）

### 为什么选阿里云

- 支付宝实名注册，国内无门槛
- 经济型 e 实例 99元/年（2C2G），续费同价
- 国内访问速度快，学生/教师端体验好
- 后续可平滑升级到 2C4G / 4C8G
- Docker 镜像加速（阿里云 ACR）国内拉取秒级

### 内存分配（生产 voice/tts 全开版，2026-08-06 实测修正）

| 服务 | 内存 | 说明 |
|------|------|------|
| PostgreSQL 16 | ~512MB | |
| Redis 7 | ~128MB | |
| Spring Boot Backend | ~1GB | |
| **Voice（ASR=dashscope + SER=on）** | **6G** | emotion2vec+ 加载峰值 >4.2GB，2G/4G 会 OOM；SER=off 时 512M 即可 |
| TTS（CosyVoice 云端合成） | ~512MB | |
| 宿主 Nginx | ~64MB | |
| 系统 + swap | ~300MB | |
| **合计（生产全开）** | **约 9G** | 测试环境（不含 voice/tts）约 2G |

> 2C2G 建议开启 2GB swap 兜底；2C4G 无需 swap。**含 voice 的生产环境需 6G+ 内存**（`VOICE_MEMORY_LIMIT=6G`，见 .env.example）。

### 备选：腾讯云轻量应用服务器

| 资源 | 配额 |
|------|------|
| CPU | 2 vCPU |
| 内存 | 2GB |
| 磁盘 | 50GB SSD |
| 带宽 | 4Mbps |
| 费用 | 约 100元/年（新用户）|

注册地址：https://cloud.tencent.com

---

## 二、CI 验证 + 发布架构

```
开发者 git push main
        │
        ▼
┌─────────────────────────┐
│   GitHub Actions CI     │  ← 自动质量门禁（push 即触发）：后端编译 + 测试 + 覆盖率
└─────────────────────────┘   + 前端三端构建 + 测试 + 覆盖率 + 漏洞扫描（约 2 分钟）
        │ (全绿)
        ▼
┌─────────────────────────┐
│   本地执行 ./deploy.sh   │  ← 唯一发布通道（DOC-063，2026-08-07）
│  1. 变更检测（git diff） │     rsync 增量同步源码 → 服务器本地构建 → 重启 + 健康检查
│  2. rsync 增量同步源码   │
└─────────────────────────┘
        │
        ▼
┌─────────────────────────┐
│   阿里云 ECS (x86_64)   │  ← 真实环境：源码就地构建（Docker layer 缓存复用）
│   - PostgreSQL / Redis  │     backend(18082) / voice / tts / 宿主 nginx(443)
│   - backend/voice/tts   │
└─────────────────────────┘
```

> ⚠️ 发布通道决策（DOC-063，2026-08-07）：**取消 GitHub CD，部署统一走真实环境（deploy.sh）**。
> 背景（doing/72 §2 深度分析）：服务器→GHCR 带宽 ~1MB/s，voice-service 镜像 2.26GB 首次全量 36min+ 且
> unexpected EOF 抖动整次失败；CD 自动发布链路 14 个坑（触发断裂/大小写/重试/健康探针/并发/顺序 bug 等）。
> deploy.sh 通道把跨网传输从 GB 级（镜像 pull）降到 MB 级（源码 rsync），服务器本地构建复用 layer 缓存。
> CI 保留为纯质量门禁：`git push main` → CI 四个 job 全绿 → 本地 `./deploy.sh` 发布。
>
> 重新引入 CD 的演进条件（doing/72 §2.4）：多环境/多人协作、服务器带宽 ≥10Mbps 或内网镜像加速、合规审计留痕要求——当前均不满足。

---

## 三、一次性设置步骤

### Step 1：购买阿里云 ECS

1. 登录 https://www.aliyun.com → 控制台 → ECS → 创建实例
2. 付费模式：**包年包月**（经济型 e 实例 99元/年）
3. 地域：选离学校近的（如华东1-杭州、华南1-深圳）
4. 实例规格：**ecs.e-c1m1.large**（2C2G）或 **ecs.e-c1m2.large**（2C4G）
5. 镜像：**Ubuntu 22.04 64位**
6. 存储：40GB ESSD Entry
7. 网络：分配公网 IPv4，带宽 3Mbps
8. 安全组：新建，开放 TCP 22/80/443
9. 设置 root 密码或 SSH 密钥对

### Step 2：开放安全组端口

阿里云控制台 → ECS → 安全组 → 配置规则 → 入方向：

| 端口 | 协议 | 授权对象 | 说明 |
|------|------|---------|------|
| 22 | TCP | 0.0.0.0/0 | SSH（建议限制 IP） |
| 80 | TCP | 0.0.0.0/0 | HTTP |
| 443 | TCP | 0.0.0.0/0 | HTTPS |

### Step 3：初始化服务器

```bash
# SSH 登录（用 root 或你创建的用户）
ssh root@<公网IP>

# 克隆项目（或 scp deploy/ 目录过去）
git clone https://github.com/<your-username>/AI-Counseling-System.git
cd AI-Counseling-System/deploy

# 运行初始化脚本
chmod +x setup-server.sh
./setup-server.sh

# 重新登录使 docker 组生效
exit
ssh root@<公网IP>
```

### Step 4：配置环境变量

```bash
cd /guju/mindsafe/deploy
cp .env.example .env
vim .env
```

必填项（完整模板见 `deploy/.env.example`，键名以 2026-08-06 切换后的新命名为准）：
```env
DB_PASSWORD=<强密码>
REDIS_PASSWORD=<强密码>
# 必填：prod profile 下缺失会 fail-fast 拒绝启动
JWT_SECRET=<openssl rand -base64 48 生成>
# 字段加密开关：试运行期保持 false（不启用终态，见 doing/64），无需配 ENCRYPTION_KEY
ENCRYPTION_ENABLED=false
# LLM 主模型（新命名，旧 LLM_API_KEY 已废弃）
LLM_PRIMARY_API_KEY=sk-your-deepseek-key
LLM_PRIMARY_BASE_URL=https://api.deepseek.com
LLM_PRIMARY_MODEL=deepseek-v4-flash
# LLM 备份模型（可选，留空 = 单模型）
LLM_BACKUP_API_KEY=
LLM_BACKUP_BASE_URL=https://dashscope.aliyuncs.com/compatible-mode/v1
LLM_BACKUP_MODEL=qwen-plus
# 语音合成（阿里云百炼 CosyVoice，ASR=dashscope 时也用它）
DASHSCOPE_API_KEY=sk-ws-...
# ASR/SER：dashscope + emotion2vec+ 需 6G 内存（加载峰值 >4.2GB，2G/4G 会 OOM）
ASR_ENGINE=dashscope
SER_ENABLED=true
VOICE_MEMORY_LIMIT=6G
# 监护人同意（AUTH-040，PIPL §31）：生产保持 false（age<14 走 SMS 验证码闭环）；变量名必须带 MINDSAFE_ 前缀
MINDSAFE_CONSENT_TRIAL_AUTO_GRANT=false
```

> ⚠️ 2026-08-06 切换教训：`CONSENT_TRIAL_AUTO_GRANT`（缺 MINDSAFE_ 前缀）、`VOICE_MEM_LIMIT`、`LLM_API_KEY` 等旧变量名已废弃，配置不生效且日志无告警——只认 `.env.example` 中的键名。

### Step 5：GHCR 登录（服务器上）

> ⚠️ 已停用（DOC-063，2026-08-07）：取消 CD 后镜像不再推送/拉取 GHCR，无需登录。
> 服务器上若存在历史登录凭据（`~/.docker/config.json` 中 ghcr.io 项），可安全删除。

### Step 6：配置本地部署环境（替代原 GitHub Secrets）

本地机器（执行 deploy.sh 的机器）配置：

| 配置 | 值 |
|-------------|-----|
| `MINDSAFE_SERVER` | 环境变量：`export MINDSAFE_SERVER=mindsafe@<公网IP>`（建议写入 `~/.zshrc`；deploy.sh 未设置时直接报错退出） |
| SSH 免密 | `ssh-copy-id mindsafe@<公网IP>`（deploy.sh 全程 SSH 免密执行） |
| rsync 3.x | macOS 默认 `/usr/bin/rsync` 为 openrsync 子集，与服务器不兼容（dist 传输 SIGSEGV），须 `brew install rsync`（deploy.sh 自动前置 PATH） |

> 原 CD secrets（`DEPLOY_HOST` / `DEPLOY_USER` / `DEPLOY_SSH_KEY` / `DEPLOY_KNOWN_HOSTS` / `SMOKE_URL`）已随 CD 停用（DOC-063）。
>
> ⚠️ **环境下线台账（2026-12-01 更新）**：生产环境已于 2026-11-03/04 主动清理——`/guju/mindsafe` 整目录（含 `deploy/.env` 内 JWT_SECRET、DB/Redis 口令、LLM/SMS 密钥、企微 secret）、容器与模型卷全部移除，nginx mindsafe 站点配置改名 `.bak` 停用，18082 不再监听。发布密钥回收进度：`DEPLOY_SSH_KEY` **已从 GitHub Secrets 删除**，服务器端 `mindsafe-cd-deploy` 授权公钥**已撤销**（撤销前原 `authorized_keys` 双备份保留于本机与服务器 `~/.ssh/authorized_keys.bak-20261201`，复建环境时回补公钥即可恢复通道）。其余 CD 标识类 secret 仍在 GitHub 但无 workflow 消费。本指南下述 deploy.sh 全流程命令在环境复建前不可执行；残留清理项（数据卷 `deploy_pgdata`/`deploy_dbbackups`/`deploy_redisdata`、镜像 `deploy-backend`/`deploy-tts-service`、nginx 配置备份需 root）见 design/04 §5.4 台账。

> 冒烟测试（DA-04 议决：自动门禁）：后端部署时 deploy.sh 自动上传并执行 `tests/e2e/smoke-test.sh`（服务器现场，默认路径断言，BASE_URL=http://localhost:18082）；失败中止部署（部署状态不更新），可 `SKIP_SMOKE=1 ./deploy.sh` 显式跳过（逃生口）。自动门禁不跑教师/管理员链路（凭据不进 ssh 命令行，由后端 `*IT.java` 覆盖）；手动补充：`ssh $SERVER 'cd /guju/mindsafe && TEACHER_USER=x TEACHER_PASS=x ADMIN_USER=x ADMIN_PASS=x BASE_URL=http://localhost:18082 bash tests/e2e/smoke-test.sh'`。

### Step 7：首次部署（生产）

```bash
# 1. 初始化服务器环境（Docker、swap、目录结构；setup-server.sh 会完整同步 deploy/ 到 /guju/mindsafe/deploy/，AUD-002）
cd deploy && bash setup-server.sh

# 2. 配置 .env（见 Step 4）后启动生产栈（deploy/ 目录，compose 文件 docker-compose.prod.yml）
cd /guju/mindsafe/deploy
cp .env.example .env   # 首次执行 setup-server.sh 已自动生成，未生成时手动拷贝
vim .env
docker compose -f docker-compose.prod.yml up -d
bash ../service-manager.sh status   # 全部服务健康检查

# 3. 之后每次发版走唯一发布通道（DOC-063，2026-08-07）：git push main → CI 全绿 → 本地 ./deploy.sh
#    ./deploy.sh（自动检测变更、选择性构建/上传/重启，全程 SSH 免密）即真实环境发布：
#    export MINDSAFE_SERVER=mindsafe@<服务器IP> && ./deploy.sh
```

> ⚠️ **首次 prod 切换（AUD-003）**：若该服务器此前用 `docker-compose.test.yml` 启动过测试环境，
> 必须先将 test 环境 down 掉（两个 compose 共用 `container_name` 与 `mindsafe-internal` 网络，残留会报
> `container name already in use`）：
>
> ```bash
> cd /guju/mindsafe/deploy
> docker compose -f docker-compose.test.yml down
> docker ps -a | grep mindsafe-   # 确认仅剩 postgres/redis（数据卷保留），backend/nginx 无残留
> docker compose -f docker-compose.prod.yml up -d
> ```
>
> deploy.sh 侧已做兜底（service-manager.sh 重启前幂等清理同名应用容器，不触碰数据库/Redis），
> 但首次人工部署仍建议按上述步骤手动清理，避免 up 阶段报错。

> 2026-08-06 切换后生产统一走 `/guju/mindsafe/deploy/`（prod profile）；`docker-compose.test.yml` 仅用于轻量测试环境（不含 voice/tts），nginx 配置以宿主 nginx  为准。
> 部署后冒烟已由 deploy.sh 自动执行（DA-04，默认路径断言）；手动重跑：`ssh $SERVER 'cd /guju/mindsafe && BASE_URL=http://localhost:18082 bash tests/e2e/smoke-test.sh'`（教师/管理员链路需额外携带 `TEACHER_USER/TEACHER_PASS/ADMIN_USER/ADMIN_PASS` 环境变量，账号从首次部署种子数据获取）。

---

### Step 8：部署可观测性与审计输出（DOC-077/078，deploy.sh 内建自动能力）

deploy.sh 内建部署计时、监控与审计（设计见 design/04 §5.8/§5.9），无需额外配置，每次部署自动产出：

1. **固定格式汇报**：组件/结果（含失败步骤自动推导）/总耗时/步骤明细条形图/信号/建议/日志路径——成功与失败均输出，失败时按失败模式知识库自动给出修复指引
2. **结构化日志与快照**：全量输出 `logs/deploy/deploy-<ts>.log`（本地工作区，gitignore 不入库，ts=YYYYMMDD-HHMMSS），日志末尾含统计段（`deploy_result=`/`signal=`/`step_*_ms=`）供基线解析；部署成功时 `.deploy-state` 追加快照（LAST_DEPLOY_DURATION_MS 等）
3. **监控信号分级**：OK / WARN / CRITICAL——基于最近 10 次部署基线（mean/p90/max）与绝对+相对阈值判定，**部署失败强制 CRITICAL**
4. **自动修复（幂等安全边界内，红线不破）**：L2 rsync 常规失败自动 `--bwlimit=4096` 降速重试；L3 镜像构建失败自动 `docker builder prune -f` 清缓存重试；不自动回滚/审批（发布红线不变）
5. **部署后自动审计**：每次部署结束（含失败）自动执行回归分析——窗口最近 10 次日志 → R1-R6 规则（步骤耗时回归/成功率 <80% WARN、<60% CRITICAL/失败模式聚类/连续 3 次上升趋势/信号漂移 ≥50%/日志完整性）→ 审计报告全文落盘 `logs/deploy/audit-<ts>.md` + 终端 5 行摘要（结论/样本/修复/报告）；部署日志自动轮转（上限 50 份）

**CRITICAL 处置**：查看终端修复指引或 `logs/deploy/audit-<ts>.md` 问题清单（[Pn][LEVEL] 编号 + 按步骤原因映射的修复建议，如 build-images→磁盘/网络、rsync→上行带宽、smoke→LLM/TTS、restart→voice 模型）→ 修复后重跑 `./deploy.sh`；历史基线随部署次数自动更新（基线排除本次日志防自污染）。

---

## 四、域名配置（可选）

| 端 | 域名示例 | 说明 |
|----|---------|------|
| 学生端 | `app.yourschool.cn` 或直接用 IP | Nginx default_server |
| 教师端 | `teacher.yourschool.cn` | 修改 nginx/default.conf 中 server_name |

DNS 设置：A 记录 → 阿里云 ECS 公网 IP

> ⚠️ **ICP 备案**：国内服务器绑定域名必须完成 ICP 备案（阿里云有备案入口，约 7-15 个工作日）。
> 测试阶段直接用公网 IP 访问即可，无需备案。

修改教师端域名（宿主 nginx，D-19 + DA-13：配置走仓库 `deploy/nginx/host/` 版本化位，发布走 ./deploy.sh）：
```bash
# 修改 deploy/nginx/host/nginx.conf 的 server_name 后提交，执行 ./deploy.sh 自动：
#   备份 → 上传 /etc/nginx/ → nginx -t 门禁 → nginx -s reload
# 紧急情况下直接改宿主文件（下次部署会被仓库配置覆盖）：
vim /etc/nginx/nginx.conf
nginx -t && nginx -s reload
```

### HTTPS 证书（生产必做，宿主 nginx 承载 443）

⚠️ **2026-08-06 切换后的架构事实（DA-13 更新）**：80/443 由**宿主 nginx**（`/etc/nginx/nginx.conf`）直接监听，prod compose 的 nginx 服务**已删除**（2026-08-08，DA-13 议决 a+b）。宿主配置版本化于仓库 `deploy/nginx/host/`，每次部署由 deploy.sh 同步（备份 → 上传 → `nginx -t` 门禁 → reload）。首次需从宿主机回填：`scp $MINDSAFE_SERVER:/etc/nginx/nginx.conf deploy/nginx/host/`（详见 deploy/nginx/host/README.md）。

证书签发（certbot，证书目录 `/etc/nginx/ssl/`，nginx.conf 引用 `ssl_certificate`）：

```bash
# 1. 安装 certbot（Ubuntu）
apt install -y certbot

# 2. 首次签发（standalone 模式，需要 80 端口空闲）
mkdir -p /etc/nginx/ssl
certbot certonly --standalone -d yun.gxjugu.com --agree-tos -m <你的邮箱>
# 将证书链拷贝到 nginx 读取路径（或同步修改 nginx.conf 的 ssl_certificate 路径）
cp /etc/letsencrypt/live/yun.gxjugu.com/fullchain.pem /etc/nginx/ssl/yun.gxjugu.com.pem
cp /etc/letsencrypt/live/yun.gxjugu.com/privkey.pem /etc/nginx/ssl/yun.gxjugu.com.key
nginx -t && nginx -s reload

# 3. 自动续期（续期后拷贝 + reload）
# 建议写 /etc/letsencrypt/renewal-hooks/deploy/copy-nginx-cert.sh 处理拷贝与 reload
```

> 域名变更时同步修改 `/etc/nginx/nginx.conf` 的 `server_name`/`ssl_certificate` 与 `.env` 的 `CORS_ORIGINS`。

### 端侧 ONNX 模型投放（语音唤醒/声纹，发布前端前必做）

学生端语音唤醒（whisper-tiny）与声纹登录（wespeaker）均为浏览器内推理，前端配置为 `SAME_ORIGIN` 同源加载（`/mindsafe/models/`）。**模型不入仓**（.gitignore），由 `prepare-models.sh` 下载到本地 `frontend/student-h5/public/models/`，Vite 构建后**随 dist 一并 rsync 上传**（D-19：DA-06 反转后 deploy.sh 不再排除 models/，模型随 dist 部署，无需服务器侧单独投放）；deploy.sh 构建 dist 前置执行 `prepare-models.sh --verify` 校验，模型缺失直接拦截部署：

```bash
# 本地准备（首次或模型文件缺失时）
bash deploy/scripts/prepare-models.sh   # 下载到 frontend/student-h5/public/models（约 50MB）

# 部署：deploy.sh 自动完成「verify 前置校验 → 构建 dist（含 models/）→ rsync 上传 → nginx reload」
./deploy.sh --student

# 校验：模型文件经 /mindsafe/models/ 可 200 访问（浏览器 Network 面板逐请求确认）
```

> 2026-08-06 切换事实：`dist/models` 从旧部署目录 `cp` 迁移（50MB），`--exclude 'models/'` 保证后续 deploy.sh 不回删。若未投放，唤醒/声纹功能 404 失效（对话主路径不受影响）。

### 宿主 nginx 结构与前端路径（2026-08-06 切换教训固化）

**流量入口**：`/etc/nginx/nginx.conf` 的 `yun.gxjugu.com` 443 server 是生产主入口（`/api/`、`/ws/` 反代到 `127.0.0.1:18082`）；80 端口仅由 `nginx.conf` 的 301 server 处理。**`/etc/nginx/conf.d/*.conf` 未被 include（nginx.conf 只 `include mime.types`），在其中加配置不生效**——不要往 conf.d 里放站点配置。

**前端静态路径规则**（nginx.conf 443 server 内）：

| 前端 | nginx root/alias 必须指向 | 说明 |
|------|--------------------------|------|
| 学生端 `/mindsafe/` | `/guju/mindsafe/frontend/student-h5/dist/` | 含 sw.js/index.html/ort/models 特殊 location |
| 教师端 `/teacher/` | `/guju/mindsafe/frontend/teacher-web/dist/` | |
| 家长端 `/parent/` | `/guju/mindsafe/frontend/parent-h5/dist/` | |

> deploy.sh 已内置校验（部署后检查 nginx.conf 是否指向以上目录，未对齐会失败退出）。修改后必须 `nginx -t && nginx -s reload`；备份先 `cp nginx.conf nginx.conf.bak-$(date +%Y%m%d-%H%M)`。

### 切换与回归验证要点（2026-08-06 经验）

1. **切后端流量**：只改 `nginx.conf` 443 server 的 `proxy_pass`（18081→18082），两处（`/api/` 与 `/ws/`）；改完看 `nginx -t` + `tail /var/log/nginx/error.log` 的 `upstream` 字段确认真实落点
2. **验证新套特征**（防“老套活着时正常响应”的假验证）：登录后核对 JWT 签名算法（新套 HS512+iss/aud vs 老套 HS384）；SSE 首个事件 `type:emotion` 为新套特征
3. **curl 陷阱**：curl `127.0.0.1` 无 SNI/Host 头会落默认 server（假 404）——必须 `-H 'Host: yun.gxjugu.com' -k https://127.0.0.1/...` 或直连域名
4. **回滚通道**（见 design/doing/65 §2.4）：老套容器 `docker compose start` 恢复 18081；nginx 备份 `nginx.conf.bak-switch-20260806-1505`；数据双备份保留

---

## 五、日常开发流程

```bash
# 本地开发（只需编辑器，不需要跑服务）
git checkout -b feature/xxx
# ... 编码 ...
git add . && git commit -m "feat: xxx"
git push origin feature/xxx

# 创建 PR → GitHub Actions CI 自动编译检查
# Merge 到 main → 本地执行 ./deploy.sh 发布到阿里云 ECS（唯一通道，DOC-063）
# 浏览器访问 https://yun.gxjugu.com/mindsafe/ 验证
```

本机需要：代码编辑器 + Git + rsync 3.x（macOS 用 `brew install rsync`）。不需要跑 Docker、不需要大内存（构建在服务器完成）。

---

## 六、已创建的文件清单

| 文件 | 用途 |
|------|------|
| `.github/workflows/ci.yml` | PR 检查（后端编译 + 测试 + 前端构建 + 覆盖率 + 漏洞扫描） |
| ~~`.github/workflows/cd.yml`~~ | ~~自动部署（Build → GHCR → SSH）~~ **已删除（DOC-063，2026-08-07）**，历史见 doing/72 §2.2 |
| `deploy/docker-compose.test.yml` | 轻量测试环境（不含 voice/tts） |
| `deploy/docker-compose.prod.yml` | 完整生产环境（含 voice/tts） |
| `deploy/nginx/default.conf` | Nginx 双域名反向代理 |
| `deploy/setup-server.sh` | 服务器一键初始化（含 Docker 镜像加速；AUD-002 已对齐：完整同步 deploy/ 至 /guju/mindsafe/deploy/） |
| `deploy/.env.example` | 环境变量模板 |
| `deploy/scripts/prepare-models.sh` | 端侧 ONNX 模型投放（语音唤醒/声纹） |
| `frontend/Dockerfile` | 前端打包镜像（CI 用） |
| `backend/Dockerfile` | 后端多阶段构建镜像 |

---

## 七、镜像加速（可选优化）

### 方案 A：阿里云 Docker 镜像加速（推荐）

setup-server.sh 自动配置（R-1：通过 `ALIYUN_MIRROR_ID` 环境变量写入阿里云 ACR 官方加速地址 `https://<ID>.mirror.aliyuncs.com`，不再使用第三方镜像源）：

```bash
# 服务器上执行 setup-server.sh 前导出你的专属 ID（阿里云控制台 → 容器镜像服务 → 镜像加速器）
export ALIYUN_MIRROR_ID=<你的ID>
cd deploy && ./setup-server.sh

# 未设置 ALIYUN_MIRROR_ID 时脚本跳过镜像加速（不写入第三方源），基础镜像直接走 Docker Hub
# 已含 registry-mirrors 的 daemon.json 不会被覆盖（保留已有配置）

# 手动配置方式（等价）：
sudo mkdir -p /etc/docker
sudo tee /etc/docker/daemon.json <<EOF
{
  "registry-mirrors": ["https://<你的ID>.mirror.aliyuncs.com"]
}
EOF
sudo systemctl daemon-reload
sudo systemctl restart docker
```

### 方案 B：~~换用阿里云 ACR（GHCR 太慢时）~~

> 已停用（DOC-063）：取消 CD 后无 GHCR 推送/拉取，本方案无适用场景；若未来恢复 CD 且带宽未升级，再评估。

---

## 八、注意事项

1. **2C2G 内存紧张**：建议开启 swap（setup-server.sh 已自动配置 2GB swap）
2. **~~GHCR 私有镜像~~**：已随 CD 停用（DOC-063），服务器无需 docker login ghcr.io
3. **x86_64 架构**：阿里云经济型为 x86，CI 构建无需指定 platform（默认 amd64）
4. **数据备份**：备份统一走 `deploy/backup.sh`（AUD-032：cron 已由 setup-server.sh 幂等接线 `0 2 * * * /guju/mindsafe/deploy/backup.sh >> /guju/mindsafe/logs/backup.log 2>&1`（D-03：路径含 deploy/ 前缀，服务器实际部署位置，勿写成无前缀形态），脚本内部分层保留日 7/周 4/月 3）+ `deploy/restore.sh` 恢复。OD-007（2026-08-05）已移除原 docker-compose.prod.yml 中的 `db-backup` 定时容器（与 backup.sh 双写同一 volume 为真冗余）。**恢复演练**：在非生产库或低峰期执行 `./restore.sh daily/<备份名>.dump`（脚本会自动先打 safety snapshot，失败不覆盖原库），演练后核对 `pg_restore --list` 输出与关键表行数；每季度至少一次，演练记录追加到本文件「运维记录」节
5. **HTTPS**：测试阶段（docker-compose.test.yml）用 HTTP 即可；生产（docker-compose.prod.yml）已强制 TLS，首次部署先按「HTTPS 证书」节签发证书
6. **安全组**：SSH 端口建议限制来源 IP，避免暴力破解
7. **续费**：经济型 e 实例首购 99元/年，续费同价（阿里云活动期）；关注续费提醒
8. **端侧模型**：发布 student-h5 前必须先跑 `deploy/scripts/prepare-models.sh`（见「四、端侧 ONNX 模型投放」），否则语音唤醒/声纹不可用

## 九、配置变更流程

> 本系统采用分层配置架构（design/06 配置与外部服务依赖设计，源：design/57），改配置不改代码。

| 配置类型 | 文件位置 | 变更方式 |
|---------|---------|--------|
| 密钥/凭证 | `deploy/.env` | 改 .env + `docker compose up -d` 重启 |
| 声纹阈值/引导脚本/唤醒参数 | `backend/counseling-app/src/main/resources/application.yml` 的 `mindsafe.system-config` | 改 yml + 重新构建后端镜像 + 重启 |
| TTS 音色/方言/情感 | `backend/tts-service/config.yaml` | 改 yaml + 重新构建 tts-service 镜像 + 重启 |
| TTS 模型名 | `.env` 的 `DASHSCOPE_TTS_MODEL` | 改 .env + `docker compose -f docker-compose.prod.yml up -d tts-service`（DC-003：非 prod 与 prod compose 均已透传，改 .env 对两通道均生效） |
| ASR/SER 模型名/情绪标签 | `backend/voice-service/config.yaml` | 改 yaml + 重新构建 voice-service 镜像 + 重启 |
| ASR 引擎切换 | `.env` 的 `ASR_ENGINE` | 改 .env + `docker compose up -d voice-service` |
| 前端运行时配置 | 自动从 `GET /api/v1/system/config` 拉取 | 后端配置变更后前端自动生效（5min 缓存） |

### 数据库迁移与回滚（ARCH-009 E-4，2026-08-06）

> 迁移位于 `backend/counseling-app/src/main/resources/db/migration/`（Flyway V1~V33）；回滚脚本位于同级 `rollback/`。

| 版本范围 | 回滚策略 | 说明 |
|---------|---------|------|
| V1~V27 | **不补 down 脚本，由 `deploy/restore.sh` 备份恢复承担** | 逐迁移 DDL 类型核验完成（见 design/doing/69 §3.4 完整清单）：纯结构 15 个（早期架构根基）、数据类不可逆 10 个（V3/V4/V5/V6/V8/V14/V17/V25/V26/V27：INSERT/UPDATE 改写）、扩展类 2 个（V15 pgcrypto / V24 vector，生产库删除风险高）。显式接受「不可逆迁移清单」 |
| V28~V33 | 已有 down 脚本（`rollback/` 6 个） | 维持现状，按现有 E2 演练体系执行 |
| **V34+（强制）** | **必须带 down 脚本 + 演练记录** | 发布检查项：新迁移 PR 未附 `rollback/Vxx__*.rollback.sql` 或未登记演练记录 → 禁止合并 |

**发布检查项（V34+ 迁移）**：
1. 迁移文件：`migration/Vxx__xxx.sql`
2. 回滚脚本：`rollback/Vxx__xxx.rollback.sql`（同 PR 提交）
3. 演练记录：scripts/ E2 体系登记回滚演练结果
4. 三项齐全方可合并发布；缺任一 → CI 人工门禁拦截

---

## 十、监控与告警

生产环境建议启用 Prometheus + Grafana + Alertmanager 监控栈：

```bash
# 在主服务运行后启动监控（独立 compose，不影响主服务）
# 前置：.env 中已设置 GRAFANA_PASSWORD（强密码，缺省 compose 直接 fail-fast）
cd deploy
docker compose -f docker-compose.monitoring.yml up -d
```

- **Prometheus**：仅 internal 网络可达（不公网暴露，`docker exec` 可查 UI）；抓取后端 `/actuator/prometheus` + tts/voice 服务 `/metrics`
- **Grafana**：`http://<服务器IP>:3002`（默认账号 admin，密码为 .env 的 `GRAFANA_PASSWORD`，关闭开放注册）
- **Alertmanager**：接收 Prometheus 告警，推送企业微信应用消息（仅 internal 网络可达）
- **数据源**：Grafana 已预配置 Prometheus 数据源（`deploy/monitoring/grafana/provisioning/`）

关键监控指标：
- `http_server_requests_seconds`：API 响应时间（后端）
- `hikaricp_connections_active`：数据库连接池（后端）
- `jvm_memory_used_bytes`：JVM 内存（后端）
- `tts_synthesize_requests_total` / `tts_engine_available`：TTS 合成量与引擎可用性
- `voice_analyze_requests_total` / `voice_asr_ready` / `voice_ser_ready`：语音分析量与引擎就绪状态

告警规则（`deploy/monitoring/alert-rules.yml`，P1-10）：
- 服务不可达（后端/TTS/语音，critical）：离线 1 分钟即告警
- 后端 5xx 错误率 > 5% / P95 延迟 > 2s（warning）
- TTS 全部引擎不可用（critical）与合成失败率 > 50%（warning）
- 语音分析失败/超时率 > 50%（warning）

告警通道：Alertmanager → 企业微信应用消息（复用 .env 的 `WECOM_CORP_ID`/`WECOM_AGENT_ID`/`WECOM_SECRET`），
接收人 `WECOM_ALERT_TO_USER`（企微 userid，`@all` 需全员权限）；未配置时告警仅留存 Alertmanager 不推送（日志可见）。
业务告警（SlaEscalationScanner）仍走企业微信 Webhook（`ALERT_WECOM_WEBHOOK_URL`），两者独立。

- **nginx 宿主服务探测**（F-30，板块11 P1-1 修复 2026-08-12）：后端容器经 `MINDSAFE_MONITORING_SERVICE_PROBES_NGINX` 探测宿主机 nginx `/health`。**默认空 = 不探测**（配置库不再硬编码公网 IP：换机部署不会静默指向旧主机地址产生假健康，公网地址也不外露入库）；真实部署时在 .env 填写宿主机可达地址，如 `MINDSAFE_MONITORING_SERVICE_PROBES_NGINX=http://<宿主机内网IP>`——未配置时该探测缺失会显式告警而非静默假健康。

---

## 2026-12-19 远程 UAT 复建记录（独立测试项目 `mindsafe`）

> 背景：2026-11-03/04 生产环境清理后台账保留（生产数据未恢复）；2026-12-19 按项目负责人指令在同一远程服务器（`116.8.109.229`，mindsafe SSH 密钥登录）复建**独立 UAT 项目**用于 toC 全流程验证。权威验证记录见 `reports/toc-full-flow-2026-12-19.md`。

### 已执行操作

1. **目录与提权**：由 root 创建 `/guju/mindsafe` 并 chown 给 `mindsafe`（`/guju` 为 root 所有；不复用遗留 `deploy_pgdata`/`deploy_redisdata`/`deploy_dbbackups` 旧卷，也不删除它们）。
2. **独立 Compose 项目**：`deploy/docker-compose.prod.yml` 顶层新增 `name: mindsafe`（项目卷 `mindsafe_pgdata`/`mindsafe_redisdata`/`mindsafe_dbbackups`；容器名仍为 `mindsafe-*`；网络 `mindsafe-internal` 固定名）。
3. **代码同步**：因本次变更未 commit/push（以及 `deploy.sh` 干净工作树 + CI 门禁 + 全量 nginx 同步不适用于当前共享服务器），采用手动 `rsync` 同步 `backend/`（排除 target/.env）、`deploy/`（排除 .env）、`service-manager.sh`、`tests/e2e/`、`frontend/parent-h5/dist/` 至 `/guju/mindsafe`。
4. **远程 `.env`**：新建 `/guju/mindsafe/deploy/.env`（600 权限；随机生成 DB/Redis/JWT/加密占位/Grafana 密钥；`SMS_PROVIDER=logging`；LLM 初始复用本机 `backend/.env` 的 DeepSeek 配置（2026-12-19 后由项目负责人通过安全卡片提供有效 DeepSeek API Key，已安全更新 `LLM_PRIMARY_API_KEY`）；用户提供的 `DASHSCOPE_API_KEY` 用于 TTS/ASR/备用模型）。**不写入本文件/仓库**。
5. **镜像构建与启动**：
   - `docker compose -f docker-compose.prod.yml build backend tts-service` 成功；`voice-service` 镜像构建进行中（Debian/PyPI 网络慢，apt 依赖 400MB+ 下载中；完成后 `docker compose up -d voice-service` 并补 `/voice/analyze` 验证）。
   - `docker compose -f docker-compose.prod.yml up -d postgres redis backend tts-service`：pg/redis/backend/tts 均 healthy；Flyway 空库执行 **V1→V50** 成功（`tenants` 含 `TOC/active`）。
6. **宿主 nginx（不改其他站点）**：当前 `/etc/nginx/nginx.conf` 的 `yun.gxjugu.com` server 块已承载其他站点（JuguIndex 等），**禁止运行 deploy.sh 的 `sync_host_nginx` 全量覆盖**（会覆盖现有宿主配置）。本次仅写入 `/etc/nginx/programs/mindsafe.conf`（旧 `mindsafe.conf.bak-20261104-104000` 已备份为 `mindsafe.conf.bak-20261219`），内容仅含 `/api/`（SSE 代理到 `127.0.0.1:18082`）与 `/parent/`（alias `/guju/mindsafe/frontend/parent-h5/dist/` + SPA fallback + CSP）；`nginx -t` 通过后 `nginx -s reload`。旧 `.bak` 含 `location = /`（与当前配置冲突），未直接恢复。
7. **验证**：`tests/e2e/toc-device-sim.py --base-url https://yun.gxjugu.com` **PASS=35 FAIL=0**（含成长观察评估与跨家庭拒绝）；`/parent/`、`/parent/toc/login`、`/parent/toc/assessment` 返回 200。

### 已知阻塞/后续注意

- **真实 LLM 回复（已解决，2026-12-19）**：项目负责人通过安全卡片提供有效 DeepSeek API Key，已以原子写入方式更新 `/guju/mindsafe/deploy/.env` 的 `LLM_PRIMARY_API_KEY`（文件 600，mindsafe 属主；不回显、不进代码/日志）并重建 backend 容器；`toc-device-sim.py` 复测通过「AI 回复为真实模型输出（非降级话术）」断言，**PASS=35 FAIL=0**。DashScope 备用模型仍保留为降级链路。
- **TTS/ASR**：`tts-service` healthy（cosyvoice-cloud）；`voice-service` 待镜像构建完成后启动（`SER_ENABLED=true`，`ASR_ENGINE=dashscope`）。
- **备份**：未安装 cron；`deploy/backup-common.sh` 自动探测 `*_dbbackups` 会优先命中遗留 `deploy_dbbackups`，启用备份前须设 `BACKUP_VOLUME=mindsafe_dbbackups` 或清理旧卷（删卷需审批）。
- **后续正常发版**：完成 commit/push + CI 后可使用 `deploy.sh`，但需注意 root 免密（本机当前 root 公钥未授权）与 `sync_host_nginx` 覆盖风险；共享服务器建议继续使用片段式 nginx 路由。
- **远程 `.env` 变更属红线 #2**：后续调整密钥/模型配置需项目负责人确认。

### 2026-12-19 Phase B 服务端增量部署记录（his/102，DOC-132）

- **变更**：同步最新 `backend/`（含 `AUX_TOC_001`、`TocObservationService`、`TocSupportPolicy`、趋势/周报接口、观察/预警/隐私修复）、`deploy/docker-compose.prod.yml`（新增可选 env 透传）与 `tests/e2e/toc-device-sim.py`；`docker compose build backend` 成功、`up -d backend` 重建容器 healthy；**无新增 Flyway 迁移/schema 变更**。
- **新增可选配置（无需立即修改 `.env`）**：`MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE`（Aliyun 家长安全提醒专用模板，变量 `level`；未配置不误发）、`MINDSAFE_SMS_LOGGING_ECHO_CODE`（默认 true 保持试点回显；商用设 false 或切 aliyun）。
- **验证**：`tests/e2e/toc-device-sim.py --base-url https://yun.gxjugu.com` **PASS=46 FAIL=0**（新增趋势/周报/mode/RED 风险场景）；`--keep` 专项确认 `toc_observations` 观察落库、日志 `toC 会话观察已合并`、家长安全提醒 logging；隐私删除后等待 12s 查库 `orphan_profiles=0`；详见 `reports/toc-phase-b-2026-12-19.md`。
- **注意事项**：远程为共享服务器，继续使用片段式 nginx（不要跑 `deploy.sh sync_host_nginx`）；~~`voice-service` 镜像仍在构建中~~ → **2026-12-20 已启动 healthy 并完成 `/voice/analyze` 真实 ASR/SER 验证**；真实短信需提供阿里云凭证与专用模板。

### 2026-12-20 发布就绪加固增量部署记录（his/102 TOC-UP-007，DOC-133）

- **部署方式**：rsync 最新 `backend/` 到远程 `/guju/mindsafe/backend` → `cd /guju/mindsafe/deploy && docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend && ... up -d --no-build backend`（`logs/build-backend-final.rc=0`）；`mindsafe-backend` healthy（`/actuator/health` 200）；无 schema 变更（V50 不变）。
- **语音服务**：远程已有镜像 `mindsafe/voice-service:local`（2.32GB）执行 `docker compose -p mindsafe ... up -d --no-build voice-service`；容器 `mindsafe-voice` healthy（ASR=dashscope + SER=emotion2vec+ 模型自动下载到 `deploy/cache/modelscope` 并加载完成）。
- **验证**：`python3 tests/e2e/toc-device-sim.py --base-url https://yun.gxjugu.com --wav <16k_mono.wav>` **PASS=64 FAIL=0**；`voice/analyze` 真实 ASR `text_len=13` + neutral 情绪；TTS 200；多孩选择/续期防重放/隐私删除后旧家长与孩子 token 401、旧 refresh 401、config pull 无 children/preferences；专项确认 Redis `chat:memory`/`session:state`/`usage:time`/`toc:guardian-alert` 与 TOC 业务表残留 0；详见 `reports/toc-release-readiness-2026-12-20.md`。
- **注意事项**：远程共享服务器继续片段式 nginx；CI 两项既有失败已于 2026-12-20 授权修复并 CI 全绿（DOC-135，run 50627655671：Schema Snapshot Gate 固定 ubuntu-24.04；voice-service torch/torchaudio 2.10.0+cpu 消除 CVE-2026-24747；frontend 依赖 overrides；镜像源 ARG；2026-12-20 远程 UAT voice-service 镜像已同步重建为 torch/torchaudio 2.10.0+cpu（image fc20d638d441，2.34GB）并验证 healthy + `/health` UP + 真实 WAV `/api/v1/voice/analyze` 200；旧镜像备份 tag `local-pre-torch210-20261220` 保留；backend/tts/pg/redis/nginx 未动）；`SMS_PROVIDER=logging` 与 `ENCRYPTION_ENABLED=false` 仍为 UAT 配置。


## 2026-12-26 生产环境技术复建、备份/恢复演练与安全加固记录（DOC-159 / OPS-PROD-001）

> 权威报告：`reports/production-rebuild-ops-2026-12-26.md`。负责人 2026-12-26 指令执行本组（其余阻塞暂放）；本记录不含密钥值。

- **代码部署**：本地 `2b5039f1` 最新 backend 同步 `/guju/mindsafe/backend`，`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml build backend` 成功（日志 `logs/build-backend-20261226.log`）并 `up -d --no-build backend` 重建 healthy；Flyway 验证 50 迁移、schema 50 up to date（无 schema 变更）；parent-h5 本地隔离构建后上传 `/guju/mindsafe/frontend/parent-h5/dist`（旧 dist 保留 `dist.bak-20261226`；远端 index.html md5 与本地一致）。
- **回滚保留**：旧镜像 tag `mindsafe/backend:local-pre-toc-20261226`（旧镜像 `376483cd8785`，新镜像 `sha256:39f10df461e8...`）；旧前端 dist 备份与 `backups/rollback-20261226/parent-h5-dist.tar.gz`；初始数据库备份 `mindsafe_20261226_214433.dump`。
- **备份/cron/恢复演练**：`BACKUP_VOLUME=mindsafe_dbbackups` 手动备份成功（704K，`pg_restore --list` 校验通过）；mindsafe crontab 已安装 `0 2 * * * umask 077; BACKUP_VOLUME=mindsafe_dbbackups /guju/mindsafe/deploy/backup.sh >> /guju/mindsafe/logs/backup.log 2>&1`（crond 运行中）；隔离临时 PostgreSQL 容器恢复演练 `pg_restore --exit-on-error` 退出 0，计数与演练时线上一致（users=4/tenants=3/toc_accounts=31/sessions=0），临时容器/卷已删除。未触碰遗留 `deploy_dbbackups`/`deploy_*` 卷；`REMOTE_BACKUP_HOST` 仍未配置（异地备份阻断）。
- **安全加固（无 root 范围）**：`/guju/mindsafe/logs`、`backups`、`backups/daily` 权限收紧 700（备份文件 600）；`.env` 600、deploy/cache 700 确认；外部验证 TLS1.2/1.3、证书有效至 2027-03-24、HTTP→HTTPS 跳转、`/api/` 含 HSTS/CSP/XCTO/X-Frame-Options、actuator/api-docs/swagger 外部 401；`/parent/` 仅 CSP，缺 HSTS/XCTO/X-Frame-Options/Referrer-Policy（nginx location `add_header` 覆盖继承，需 root 修改 `/etc/nginx/programs/mindsafe.conf` 并 reload）；云安全组/WAF/SSH/防火墙需阿里云控制台/root，已登记阻塞；`MINDSAFE_DEVICE_SIGNATURE_MODE=OFF` 保持（固件未就绪）。
- **真实环境 UAT 复测**：远程 `tests/e2e/smoke-test.sh` 32/32 通过（教师/管理员链路因无凭据按脚本跳过）；本地 `tests/e2e/toc-device-sim.py --base-url https://yun.gxjugu.com --wav tmp/toc-probe-16k.wav` **PASS=64 FAIL=0**（真实 LLM 回复、WAV ASR、成长观察/周报/风险/隐私删除/续期防重放等）。复测后 DB 计 `toc_family_accounts=33`（全部 DISABLED）、`toc_child_profiles=0`、`users=6`（UAT 合成残留；正式对外前需负责人批准换新库/清理）。
- **密钥/发布审批**：核心 `.env` 键均 PRESENT、`.env` 600（未打印值、未轮换/未改 `.env`）；`ENCRYPTION_ENABLED=false`、`SMS_PROVIDER=logging`、`WECOM_*` 空按负责人指令保持延后；正式商用发布审批/合规仍为负责人/法务职责，本次仅完成技术复建与验证。
