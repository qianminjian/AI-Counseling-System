# CI 两项失败修复报告（2026-12-20，DOC-135）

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
| `git diff --check` | 通过 |

> 说明：本地未启动 Docker daemon，因此未在本机重建 voice-service 镜像；CI `Docker Build Smoke (tts/voice)` 会在本次涉及 `backend/voice-service/**` 的推送中自动构建镜像并做 import 冒烟；远程 UAT voice 镜像仍为修复前镜像（未擅自部署）。

## 三、影响与回滚

- 影响文件：`.github/workflows/ci.yml`、`backend/voice-service/requirements.txt`、`backend/voice-service/Dockerfile`、`deploy/scripts/prepare-funasr.sh`、`tests/unit/scripts/prepare-funasr-test.sh` 及关联设计/报告文档。
- 回滚：恢复上述文件到上一版本即可；torch 2.10.0 为 CVE 修复版本，不建议回退。
- 后续：推送后在 CI 观察 `Backend Build & Test`（Schema Snapshot Gate）与 `Dependency Vulnerability Scan`（Trivy backend）结果；voice-service 变更会触发 `Python Services Test (tts/voice)` 与 `Docker Build Smoke (tts/voice)`。

## 四、关联文件

- `.github/workflows/ci.yml`
- `backend/voice-service/requirements.txt`、`backend/voice-service/Dockerfile`
- `deploy/scripts/prepare-funasr.sh`、`tests/unit/scripts/prepare-funasr-test.sh`
- `design/BEACON.md`、`design/DESIGN-OVERVIEW.md`、`design/TASK-TRACKER.md`、`design/04_系统部署方案.md`、`design/doing/102_toC儿童陪伴聊天助手_升级方案与SPEC.md`、`DEPLOY-GUIDE.md`、`CHANGELOG.md`、`reports/toc-release-readiness-2026-12-20.md`
