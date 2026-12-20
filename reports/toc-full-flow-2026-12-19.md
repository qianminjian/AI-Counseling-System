# toC 全流程远程部署与验证记录（2026-12-19）

> 关联：`design/doing/100`（终端对话接入）、`design/doing/102`（儿童陪伴聊天助手升级 Phase A）、`design/TASK-TRACKER.md` §三十七/§三十九、`DEPLOY-GUIDE.md`「2026-12-19 远程 UAT 复建记录」。
> 环境：远程服务器 `116.8.109.229`（`mindsafe` 用户，SSH 密钥 `~/.ssh/mindsafe_deploy`；服务器提权仅用于建目录/恢复 nginx 片段，未写入文档/代码）。
> 说明：本记录不含任何密钥/token/密码；测试数据均为随机合成手机号/测试昵称/模拟设备，验证完成后已通过隐私删除接口清理（`--keep` 专项探测数据除外）。

## 1. 部署范围与结果

| 项 | 结果 |
|----|------|
| 部署目录 | `/guju/mindsafe`（新建；compose 项目名 `mindsafe`，独立新卷 `mindsafe_pgdata` / `mindsafe_redisdata` / `mindsafe_dbbackups`；遗留 `deploy_*` 卷保持不动） |
| 后端 | `docker compose -f docker-compose.prod.yml build backend` 成功；`mindsafe-backend` healthy（127.0.0.1:18082→8080） |
| 数据库迁移 | 空库 Flyway V1→V50 全部成功（含 `V50 - toc platform tenant`；`public.tenants` 含 `TOC/"toC 家庭版（平台级）"/active`） |
| TTS | `mindsafe-tts` healthy（`engine=cosyvoice-cloud`，DASHSCOPE key 有效） |
| Redis/PG | `mindsafe-redis` / `mindsafe-pg` healthy（内部网络） |
| parent-h5 | `dist` 已同步至 `/guju/mindsafe/frontend/parent-h5/dist`；宿主 nginx 新增 `/etc/nginx/programs/mindsafe.conf`（仅 `/api/` + `/parent/`，不含与当前 yun 站点冲突的 `location = /`；旧 `.bak-20261219` 备份保留；`nginx -t` 通过并 reload） |
| 公网访问 | `https://yun.gxjugu.com/parent/` 与 `/parent/toc/login`、`/parent/toc/assessment` 200 返回 parent-h5 index；`https://yun.gxjugu.com/api/...` 代理可达 |
| voice-service | 镜像构建进行中（网络较慢，apt/pip 下载中）；暂未启动，`/voice/analyze` 待补测 |

## 2. 自动化验证

| 验证项 | 结果 |
|--------|------|
| 后端全量单测 `mvn -f backend/pom.xml test` | **2567 tests, 0 failures, 0 errors, 0 skipped**（含新增 TocAssessmentService/TocGuardianAlertService/TocAssessmentController/PromptAssembly TOC 分支等） |
| parent-h5 `npm test` | **28 files / 233 tests passed** |
| parent-h5 `npm run typecheck` | 通过（tsc --noEmit 0 错） |
| parent-h5 `npm run build` | 通过（webpack 5 编译成功，仅有 entrypoint size 提示） |
| 设备全流程模拟器 `tests/e2e/toc-device-sim.py`（远程 `https://yun.gxjugu.com`） | **PASS=35 FAIL=0**：注册/refresh 双 token → 档案 → report/online/heartbeat/status/config pull → 绑定/偏好 → dialogue/session → 跨家庭隔离（会话/偏好读写）→ chat sessions(device) + SSE + TTS + close → 成长观察评估（等级/免责声明/维度/无原文/跨家庭拒绝）→ report/renew HMAC 轮换（新 token 可用、旧 token 401）→ 隐私删除（账号禁用/档案擦除/设备解绑/会话拒绝/config 不再下发 children） |
| 运行时提示词核验 | 以 `--keep` 发起 toC 会话后查库：`counseling_sessions.prompt_version = TOC_001:v0:classpath`；首条 AI 摘要为 toC 家庭版告知（「我是陪你聊天、讲故事、学知识的伙伴…不是医生，也不能代替爸爸妈妈…」）；确认 TOC 租户走陪伴提示词分支 |

## 3. 已知阻塞与待办

1. **真实 LLM 对话（已解决，2026-12-19）**：原复用本机 DeepSeek Key 在服务端返回 `401 Authentication Fails`（DashScope 备用亦额度耗尽/限流），当时 SSE 走降级话术。**2026-12-19 项目负责人通过安全卡片提供有效 DeepSeek API Key**，已安全写入远程 `/guju/mindsafe/deploy/.env`（mode 600，仅更新 `LLM_PRIMARY_API_KEY`，无回显/无代码日志）并重建 backend；模拟器复测 `PASS=35 FAIL=0`，新增断言「AI 回复为真实模型输出（非降级话术）」通过，`LLM_PRIMARY_MODEL=deepseek-v4-pro` 正常响应。
2. **voice-service 镜像构建**：服务器网络到 Debian/PyPI 镜像较慢，Docker build 仍在后台进行（`/guju/mindsafe/logs/build-voice.log`）；完成后 `docker compose up -d voice-service` 并补 `/voice/analyze` 测试（需 AUDIO fixture）。
3. **备份 cron/卷**：本次未安装 cron；遗留 `deploy_dbbackups` 卷可能被 `backup-common.sh` 自动探测命中，接入备份前需设置 `BACKUP_VOLUME=mindsafe_dbbackups` 或清理旧卷（删卷需负责人批准）。
4. **OpenAPI 快照**：`frontend/student-h5/src/__contract__/openapi.json` 仍为 8 月旧快照，新增 device/toc 端点未刷新，待后续在可访问 `/api-docs` 的环境生成（当前 prod profile 禁用 Swagger/api-docs）。（已于 2026-12-20 由 TOC-UP-009/DOC-137 刷新为 192 paths/139 schemas，见 `reports/openapi-snapshot-refresh-2026-12-20.md`）
5. 本次变更尚未 git commit/push（按规则需用户确认）；`deploy.sh` 的干净工作树/CI 门禁/全量 nginx 同步不适用于本次（采用手动 rsync + compose 构建 + 片段式 nginx 恢复）。
