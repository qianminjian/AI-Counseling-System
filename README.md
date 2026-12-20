# AI 小学生心理辅导系统

面向小学的 AI 心理辅导 SaaS 系统：学生端 AI 对话（CBT 流程 + 风险识别）+ 老师后台预警，多学校数据隔离。

## 当前状态

**生产环境仍保持下线台账**（2026-11-03/04 主动清理，2026-12-01 核实：原 `/guju/mindsafe`、容器、模型卷与 nginx 站点配置已停用/清理，`DEPLOY_SSH_KEY` 已删除）。**2026-12-19 已在同一远程服务器（116.8.109.229）复建独立 UAT 测试项目 `mindsafe`** 用于 toC 全流程验证：`/guju/mindsafe` 独立目录 + 全新数据卷 `mindsafe_pgdata`/`mindsafe_redisdata`/`mindsafe_dbbackups`（遗留 `deploy_*` 卷未复用未删除）、PostgreSQL 空库 Flyway V1→V50（含 TOC 平台租户种子）、`backend`/`tts-service`/`parent-h5` 上线，宿主 nginx 仅恢复 `/api/` 与 `/parent/` 路由片段（不改其他站点；见 `DEPLOY-GUIDE.md`「2026-12-19 远程 UAT 复建记录」与 `reports/toc-full-flow-2026-12-19.md`）。生产数据未恢复；voice-service 镜像远程构建中；2026-12-19 有效 DeepSeek API Key 已安全写入远程 `.env`（600）并重启 backend；Phase B 服务端已重建部署（无 schema 变更），远程模拟器复测 **PASS=46 FAIL=0**（含真实模型回复、观察提炼、趋势/周报、mode、RED 风险/家长泛化预警与隐私删除无孤立画像；见 `reports/toc-phase-b-2026-12-19.md`）。**2026-12-20 发布就绪加固（DOC-133）**：修复禁用账号 refresh 绕过/删除后 token 失效/隐私擦除 Redis 与 device_preferences 残留/跨家庭偏好泄漏/输出安全事件隔离/TOC 情绪标签误报/预警去重/设备 nonce 重放/入参校验等 12 类问题；`voice-service` 已启动 healthy 并实测 `/voice/analyze` 真实 ASR/SER；远程增强模拟器 **PASS=64 FAIL=0**（含 `--wav` 真实语音分析、多孩选择、隐私删除后令牌/偏好清理、续期防重放）；报告 `reports/toc-release-readiness-2026-12-20.md`。

**功能开发与审计**：学生端 H5（AI 对话、声纹登录、语音唤醒、情绪日记）+ 教师端工作台（预警/档案/大屏）+ 家长端（Taro H5，周报/同意管理）+ 管理后台（admin-web）+ 双 Python AI 边车（语音分析/TTS）+ 监控三件套已实现；CBT 对话 + 风险识别 + 人工转介链路完整。**2026-12-19 toC 家庭版**：toC 终端对话服务端全流程（V50 TOC 租户/影子用户+同意/隐私擦除/设备会话+续期/config pull children）落地并远程 UAT 模拟器验证；**儿童陪伴聊天助手升级 Phase A + Phase B 服务端**（`design/doing/102`，DOC-131/132：TOC 陪伴提示词 `TOC_001`、成长观察 L0~L4 评估 API、`AUX_TOC_001` 会话观察提炼、4 周/30 天趋势 + 完整周报 `/assessment/weekly`、L0~L4 `support_guidance` 与 `mode` 会话模式、ORANGE/RED 家长分级预警 + 阿里云专用模板配置、隐私/超时/通知链路加固、parent-h5 成长观察页（TOC-UP-008 已补近 4 周趋势/本周成长周报/兴趣演变）；toB 保持不变）。**2026-12-20 硬件终端固件全面实施（DOC-134）**：按负责人「全面实施 doing/100」指令并获 ESP-IDF 安装授权（红线 #5），完成 `design/doing/101` HW-001~007/010/011——流式分句 TTS 队列、全角标点/短句合并、休息态锁输入、中文字体+中文 UI、未绑定页 deviceCode、SSE 事件补全、通信健壮性，并修复 `esp_http_client_perform` 响应捕获为空/16KB JSON 栈缓冲/WiFi 重入等缺陷；ESP-IDF 5.4.5 首次 `idf.py build` 通过（app 1,630,736 B、merged-binary 0x710000 B、0 工程 warning）；宿主单测 63 checks、设备码脚本 8/8；**HW-008/009/012 真机录音/播放/E2E 待连接硬件**（报告 `reports/hardware-terminal-implementation-2026-12-20.md`）。测试基线：后端全量单测 **2631** 全绿（2026-12-20 发布就绪加固后）、parent-h5 233 测试 + tsc + 构建通过、远程模拟器 **PASS=64**（2026-12-20，含真实 WAV ASR）；其余端未变更保持 2026-08-13 基线。硬件终端固件实施见 `design/doing/101`（2026-12-20 已启动：HW-001~007/010/011 ✅ 首次编译通过，HW-008/009/012 真机待连接硬件；服务端已为联调准备稳定契约）。

项目设计决策与状态见 [design/BEACON.md](design/BEACON.md)。

## 技术栈

| 层 | 技术 |
|------|------|
| 后端 | Java 21 + Spring Boot 3 + MyBatis-Plus + PostgreSQL 16 (pgvector) + Redis 7 |
| 前端 | student-h5：React 19 + Vite + Tailwind CSS；teacher-web：React 19 + Ant Design 6；admin-web：管理后台；parent-h5：Taro 4 + React（his/73 已归档） |
| AI | Spring AI + Transformers.js（端侧声纹/唤醒词） |
| 部署 | Docker Compose + Nginx |

## 目录导航

| 目录 | 内容 |
|------|------|
| [backend/](backend/) | 后端源代码（Maven 多模块：common/domain/ai/service/api/app） |
| [frontend/](frontend/) | 前端应用组（student-h5 / teacher-web / admin-web / parent-h5 / shared） |
| [design/](design/) | 设计文档（14 份合并版：01–13、15）+ BEACON 项目明灯 + his/（历史归档）+ frozen/（20 份冻结区，见 STRUCTURE §2.2） |
| [firmware/](firmware/) | 硬件终端固件（ESP32-S3 ESP-IDF 工程，doing/100/101；2026-12-20 完成 HW-001~007/010/011 并首次编译通过，HW-008/009/012 真机待连接硬件） |
| [deploy/](deploy/) | 部署配置（Docker Compose、Nginx、监控） |
| [doc/](doc/) | 历史物料归档层（docx + 早期探索产物全部在 doc/his/，只读废弃，冲突以 design/*.md 为准） |
| [scripts/](scripts/) | 工具脚本 |
| [tests/](tests/) | 跨模块测试（e2e / performance / unit；含 `tests/e2e/smoke-test.sh` 与 `tests/e2e/toc-device-sim.py` toC 设备全流程模拟器，见 STRUCTURE §2.7） |

## 快速开始

```bash
# 基础设施（PG + Redis）
cd deploy && docker compose up -d

# 后端
cd backend && mvn spring-boot:run -pl counseling-app

# 学生端前端
cd frontend/student-h5 && npm install && npm run dev
```

启动任何服务前遵守端口检查红线（`.qoder/rules/core-red-lines.md` §2）。

## 约定

- 目录结构与使用规则：[STRUCTURE.md](STRUCTURE.md)
- Agent 工作规则：`AGENTS.md` + `.qoder/rules/`（Qoder / T3 Code）；`CLAUDE.md` 为 Claude Code 规则导航适配器
- 设计文档与代码一致（底线规则）：改代码必同步文档、改文档必核对代码
