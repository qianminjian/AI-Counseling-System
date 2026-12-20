# CI 两项失败修复报告（2026-12-20，DOC-135）

> **最终结果（2026-12-20）**：CI run [`50627655671`](https://github.com/qianminjian/AI-Counseling-System/actions/runs/50627655671)（head `311fd9a2`）**全部 13 个 job 通过 / conclusion=success**（Backend Build & Test、Dependency Vulnerability Scan（backend+frontend）、JDK 25 Compile Smoke、Shell Tools Test、四端 Frontend Build Check、Python Services Test（tts/voice）、Docker Build Smoke（tts/voice）；WeCom Notify on Failure skipped）。

> 范围：项目负责人 2026-12-20 授权修复 `.github/workflows/ci.yml`（红线 #2）与语音依赖升级评估。
> 触发背景：push `ba9a0e5b..77479dd0` 后 CI run `50619812488` 仅两项 job 失败：
> 1. `Backend Build & Test` → `Schema Snapshot Gate`：`E: Unable to locate package postgresql-client-16`（exit 100）
> 2. `Dependency Vulnerability Scan` → Trivy（backend）：`torch 2.6.0` CVE-2026-24747（HIGH，修复版本 `2.10.0`）

## 一、修复内容

### 1. Schema Snapshot Gate（`.github/workflows/ci.yml`）

- **根因**：`backend-build-test` 原使用 `runs-on: ubuntu-latest`；GitHub 实际 runner 镜像已切换到 **ubuntu-26.04**（CI 日志 `Runner Image: ubuntu-26.04`），其 apt 源不存在 `postgresql-client-16` 包（单测/集成/覆盖率步骤均已通过，仅该步骤因 apt 安装失败）。
- **修复**：
  - `backend-build-test` 固定 `runs-on: ubuntu-24.04`（Ubuntu 24.04 原生提供 PostgreSQL 16 客户端，`pg_dump` 16 与 `pgvector/pgvector:pg16` 服务容器主版本匹配）。
  - Schema Snapshot Gate 增加 `pg_dump --version` 输出，便于后续 runner 变化时快速定位。
  - 不改 `backend/scripts/gen-schema-snapshot.sh` 与快照文件（V50 仅数据种子，不改 schema）。

### 1b. frontend Trivy 新暴露漏洞（同一 Dependency Vulnerability Scan，推送 f44bc400 后暴露）

- 首轮修复推送（`f44bc400`，CI run `50623744181`）结果：**Backend Build & Test 通过**（Schema Snapshot Gate 修复生效）、Python Services Test 通过、前端四端构建通过；`Dependency Vulnerability Scan` 的 **backend Trivy 已通过**（torch 2.10.0 不再命中 CVE），但同一 job 的 **frontend Trivy 首次实际执行并失败**（此前被 backend 步骤失败提前阻断）：
  - `parent-h5/package-lock.json`：`source-map-js 1.2.1` → CVE-2026-93749 HIGH，修复版本 `1.2.2`
  - `student-h5/package-lock.json`：
    - `adm-zip 0.6.0` → CVE-2026-102282 / CVE-2026-77301 / GHSA-8238-w5pm-2374 / GHSA-rcw4-f5rp-g42v HIGH，修复版本 `0.6.1`
    - `sharp 0.35.0` → GHSA-rgj7-g3m4-5g8c（修复 0.35.4）/ GHSA-wq5f-xc86-pv6w（修复 0.35.5）HIGH，升级至 `0.35.5`
    - `source-map-js 1.2.1` → CVE-2026-93749 HIGH，修复版本 `1.2.2`
- **修复**：
  - `frontend/student-h5/package.json` overrides：`adm-zip` `0.6.0`→`0.6.1`、`sharp` `0.35.0`→`0.35.5`、新增 `source-map-js` `1.2.2`；
  - `frontend/parent-h5/package.json` overrides：新增 `source-map-js` `1.2.2`；
  - 使用 `npm install --legacy-peer-deps`（与 CI `npm ci --legacy-peer-deps` 语义一致）更新两份 `package-lock.json`：parent-h5 仅 `source-map-js` 一个版本变化、无多余包树改写；student-h5 为 sharp 系列平台包联动升级（30 个版本变化）+ adm-zip/source-map-js，无 `dev` 标记漂移。
- **本地验证**：`student-h5` `npm test` → **78 files / 975 tests passed**、`npm run build` 通过；`parent-h5` `npm test` → **28 files / 233 tests passed**、`npm run build` 通过。

### 1c. Docker Build Smoke 35min 超时（同一 run `50623744181`，Docker 层）

- **现象**：run `50623744181` 的 `Docker Build Smoke (voice-service)` 在 35 分钟超时被取消（`cancelled`）；失败日志显示 apt 步骤 `Get:5 https://mirrors.aliyun.com/debian trixie-updates ...` 等待 225s、`Fetched 10.2 MB in 3min 53s (44.0 kB/s)`，随后安装 ffmpeg 依赖 ~178 个包持续下载至 1982s 仍未完成。
- **根因**：GitHub Actions runner 位于 Azure centralus（北美），访问阿里云 Debian 镜像极慢；此前成功依赖 GHA 构建缓存（旧层命中），本次 torch/CVE 修复触发层重建后暴露。不是 torch 2.10 不兼容（本地 import/fbank 冒烟通过）。
- **修复**：`voice-service/Dockerfile` 与 `tts-service/Dockerfile` 增加 `ARG APT_MIRROR=https://mirrors.aliyun.com` / `ARG PIP_INDEX_URL=https://mirrors.aliyun.com/pypi/simple/`（生产/国内 deploy 默认仍走阿里云不变）；`.github/workflows/ci.yml` 的 `docker-build-smoke` 通过 `build-args` 覆盖为 `APT_MIRROR=http://deb.debian.org` 与 `PIP_INDEX_URL=https://pypi.org/simple/`，使北美 runner 使用就近源，Docker Build Smoke 回归分钟级。
- **CI 验证结果**：run `50627655671` 中 `Docker Build Smoke (tts/voice) (tts-service)` 与 `(voice-service)` 均 **success**（voice-service 含 torch 2.10.0+cpu / torchaudio 2.10.0+cpu / funasr 1.4.29 import 冒烟通过）；本地无 Docker daemon 未在本机重建镜像。

### 2. torch 2.6.0 CVE-2026-24747 升级

| 文件 | 修改前 | 修改后 |
|------|--------|--------|
| `backend/voice-service/requirements.txt` | `torch==2.6.0`、`torchaudio==2.6.0` | `torch==2.10.0`、`torchaudio==2.10.0`（与 Dockerfile `+cpu` 变体 PEP 440 匹配） |
| `backend/voice-service/Dockerfile` | `torch==2.6.0+cpu torchaudio==2.6.0+cpu` | `torch==2.10.0+cpu torchaudio==2.10.0+cpu`（仍走官方 PyTorch CPU 源） |
| `deploy/scripts/prepare-funasr.sh` | `TORCH_VERSION="2.6.0+cpu"`、`torchaudio==2.6.0+cpu`、阿里云 pytorch-wheels `-f` | `TORCH_VERSION`/`TORCHAUDIO_VERSION="2.10.0+cpu"`；torch/torchaudio 走 PyTorch 官方 CPU 源 `--extra-index-url`（其余依赖仍走阿里云 PyPI）；manifest 增加 torchaudio 版本 |
| `tests/unit/scripts/prepare-funasr-test.sh` | — | 新增版本升级断言（无 2.6.0 依赖残留）与 funasr 版本约束引号断言 |

- **附带修复**：`prepare-funasr.sh` 中 `pip install --quiet funasr>=${FUNASR_VERSION}` 未加引号，会被内层 bash 解析为输出重定向（生成 `=1.2.6` 文件而非安装约束）；现改为 `\"funasr>=${FUNASR_VERSION}\"`。
- **可用性核验**：PyTorch CPU 索引确认存在 `torch-2.10.0+cpu-cp311-cp311-manylinux_2_28_x86_64.whl` 与 `torchaudio-2.10.0+cpu-cp311-cp311-manylinux_2_28_x86_64.whl`（Docker `python:3.11-slim` 目标平台），以及 aarch64 轮子；PyTorch 2.10.0 元数据要求 Python ≥3.10；funasr 1.4.29 与 torchaudio 2.10 的 `compliance.kaldi` 模块仍存在（已验证）。

## 二、本地验证证据

| 验证项 | 结果 |
|--------|------|
| `.github/workflows/ci.yml` YAML 解析 | 通过（PyYAML `safe_load`） |
| `bash -n deploy/scripts/prepare-funasr.sh` | 通过 |
| `bash tests/unit/scripts/prepare-funasr-test.sh` | **10 通过 / 0 失败**（含版本升级与 funasr 引号断言） |
| voice-service pytest（临时 venv 安装 `requirements-lite.txt` + pytest，命令同 CI `python -m pytest -q`） | **56 passed, 1 skipped** |
| torch 2.10.0 + torchaudio 2.10.0 + funasr 1.4.29 兼容冒烟（临时 venv，Python 3.12 macOS arm64） | `torch 2.10.0 / torchaudio 2.10.0 / funasr 1.4.29` 导入成功；`torchaudio.compliance.kaldi.fbank` 存在；`Resample + fbank` 输出 `(98, 80)` 正常 |
| `frontend/student-h5` npm test / build | 78 files / 975 tests passed；build 通过 |
| `frontend/parent-h5` npm test / build | 28 files / 233 tests passed；build 通过 |
| `npm ci --legacy-peer-deps --dry-run`（两前端） | 通过（lock 与 package.json 同步，与 CI 语义一致） |
| `git diff --check` | 通过 |

> 说明：本地未启动 Docker daemon，因此未在本机重建 voice-service 镜像；CI `Docker Build Smoke (tts/voice)` 会在本次涉及 `backend/voice-service/**` 的推送中自动构建镜像并做 import 冒烟；远程 UAT voice 镜像升级见下方第五节（2026-12-20 已完成并验证）。

## 五、后续：远程 UAT voice-service 镜像同步升级验证（2026-12-20）

- **目标**：将远程 UAT（`mindsafe@116.8.109.229`，`/guju/mindsafe`，compose 项目 `mindsafe`）的 `voice-service` 镜像从 torch `2.6.0+cpu` 升级到 `2.10.0+cpu`（消除 CVE-2026-24747）并验证。
- **操作**：
  - rsync 同步 `backend/voice-service/`（16 文件中仅 `Dockerfile`、`requirements.txt` 内容变化）与 `deploy/scripts/prepare-funasr.sh` 到远程；未修改远程 `.env`；
  - 备份旧镜像：`mindsafe/voice-service:local-pre-torch210-20261220`（image `9311b88e87e9`，2.32GB）；
  - 构建：远程容器网络访问阿里云 Debian/PyTorch 源实测较慢（8MB 约 120s），因此使用临时构建上下文（不修改仓库/远程 `Dockerfile`），构建参数 `APT_MIRROR=https://mirrors.ustc.edu.cn`、`PIP_INDEX_URL=https://pypi.tuna.tsinghua.edu.cn/simple/`，torch/torchaudio `2.10.0+cpu` 轮子取自阿里云 PyTorch 镜像（`mirrors.aliyun.com/pytorch-wheels/cpu`，sha256：torch `b7cb1ec66cefb90f…`、torchaudio `d578c9bc636623c8…`），通过 BuildKit bind mount 注入不额外增大镜像层；
  - 新镜像：`mindsafe/voice-service:local`（image `fc20d638d441`，2.34GB）；
  - 部署：`docker compose -p mindsafe --env-file .env -f docker-compose.prod.yml up -d --no-build voice-service`，仅重建 `mindsafe-voice`（backend/tts/pg/redis/nginx 均未改动）。
- **验证结果**：
  - `mindsafe-voice` 状态 **healthy**；容器内版本：`torch 2.10.0+cpu` / `torchaudio 2.10.0+cpu` / `funasr 1.4.29`；
  - `GET /health`（容器内）→ `{"status":"UP","asr_engine":"dashscope","asr_model":"DashScope-Paraformer-V2","ser_model":"emotion2vec_plus_large","ser_enabled":1,"asr_ready":1,"ser_ready":1}`；
  - `mindsafe-backend`（192.168.128.5）仍 healthy，voice 日志可见 backend `GET /health` 200；
  - 容器内真实 WAV `tmp/toc-probe-16k.wav` POST `/api/v1/voice/analyze` → **HTTP 200**：`text="你好波波，今天天气真开心。"`、`emotion.label="中性"`/`label_en="neutral"`/`confidence≈1.0`、`duration_seconds=3.06`；voice 日志 `分析完成 [ASR=dashscope, SER=on]: text_len=13, emotion=neutral(1.00), duration=3.1s` 且 `转写即删完成：已删除音频临时文件 2 个`（原始音频不落库）。
- **回滚预案**：保留旧镜像 tag `mindsafe/voice-service:local-pre-torch210-20261220`；回滚时 retag 为 `mindsafe/voice-service:local` 后 `docker compose ... up -d --no-build voice-service`。

## 三、影响与回滚

- 影响文件：`.github/workflows/ci.yml`、`backend/voice-service/requirements.txt`、`backend/voice-service/Dockerfile`、`backend/tts-service/Dockerfile`、`deploy/scripts/prepare-funasr.sh`、`tests/unit/scripts/prepare-funasr-test.sh`、`frontend/student-h5/package.json|package-lock.json`、`frontend/parent-h5/package.json|package-lock.json` 及关联设计/报告文档。
- 回滚：恢复上述文件到上一版本即可；torch 2.10.0 为 CVE 修复版本，不建议回退。
- 后续：推送后在 CI 观察 `Backend Build & Test`（Schema Snapshot Gate）与 `Dependency Vulnerability Scan`（Trivy backend）结果；voice-service 变更会触发 `Python Services Test (tts/voice)` 与 `Docker Build Smoke (tts/voice)`。

## 四、关联文件

- `.github/workflows/ci.yml`
- `backend/voice-service/requirements.txt`、`backend/voice-service/Dockerfile`
- `deploy/scripts/prepare-funasr.sh`、`tests/unit/scripts/prepare-funasr-test.sh`
- `design/BEACON.md`、`design/DESIGN-OVERVIEW.md`、`design/TASK-TRACKER.md`、`design/04_系统部署方案.md`、`design/doing/102_toC儿童陪伴聊天助手_升级方案与SPEC.md`、`DEPLOY-GUIDE.md`、`CHANGELOG.md`、`reports/toc-release-readiness-2026-12-20.md`
