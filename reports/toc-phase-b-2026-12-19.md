# toC 儿童陪伴聊天助手 Phase B 优化实施与验证报告（2026-12-19）

> 对应 SPEC：`design/doing/102_toC儿童陪伴聊天助手_升级方案与SPEC.md`（§四ter Phase B 设计细化 / TOC-UP-006 服务端范围）
> 环境：远程 UAT 独立项目 `mindsafe`（`https://yun.gxjugu.com`，`/guju/mindsafe`）
> 范围：**仅服务端**（parent-h5/固件不动；固件文案与端侧入口随 doing/101 暂缓）
> 安全声明：本报告不含任何密钥/token/密码；测试数据使用随机合成手机号/测试昵称/模拟设备，验证后通过隐私删除接口清理（专项 `--keep` 检查后已人工调用隐私删除清理，并确认无孤立画像）。

---

## 一、目标与范围

按 2026-12-19 项目负责人指令，在 Phase A（`TOC_001` 陪伴提示词、成长观察 L0~L4、家长短信预警、parent-h5 成长观察页）基础上**全面实施 102 SPEC 的服务端 Phase B**：

- 会话级 toC 专属 LLM 观察提炼（`AUX_TOC_001`，非临床结构化信号，写入既有 `student_profiles`/`sessions.session_summary`，不新增原始对话存储、不新增表/列）；
- 更细维度趋势（4 个 7 天周桶 + 30 天月报 + 周对比）与成长观察历史对比；
- TOC-004 完整周报模板（新增 `GET /api/v1/toc/profiles/{profileId}/assessment/weekly`）；
- 孩子侧 L0~L4 分级处置进入提示词（支持等级指引 + 会话模式 `companion_chat|story|knowledge|song`）；
- 家长预警渠道完善（`SmsService.sendGuardianAlert` + 阿里云专用预警模板配置 + logging 回显开关）；
- 隐私与数据最小化加固（TOC 跳过学校质量评估、`TocDataEraser` 补齐会话子表清理）；
- 修复实施过程中发现的真实缺陷并复测。

**不做**：前端展示新趋势/周报字段、固件端模式入口、真实歌声合成、临床量表、任何 DB schema 变更、toB 行为变更。

---

## 二、实施方案与代码改动

### 2.1 会话级观察提炼（AUX_TOC_001）

| 项 | 内容 |
|----|------|
| 提示词 | 新增 `backend/counseling-ai/src/main/resources/prompts/aux/toc_session_observation_zh-CN_v1.0.0.md`，常量 `PromptTemplateService.AUX_TOC_001`；严格 JSON（`session_summary` + `observation`），禁止原话/姓名/校名/地址/电话、禁止诊断与风险等级 |
| LLM 调用 | `AiChatService.extractTocSessionObservation` + `AiChatServiceImpl` 实现（`callWithTimeout` 单独 30s 超时，避免 thinking 模型 14s 左右被 15s 误杀） |
| 落库清洗 | 新增 `TocObservationService`：枚举白名单、列表/长度上限、数值范围 clamp、PII 脱敏；追加到 `student_profiles.growth_track.toc_observations`（最多 20 条）；合并 `personality_traits.dominant_interests`、`resilience.self_efficacy/coping_skills_used`、`social_graph.help_seeking`（带 `_meta`，provenance=`toc_observation`）；无原始对话存储 |
| 链路切换 | `MessageSummaryService.generateSummaryAsync`：TOC 租户走 `AUX_TOC_001` 单次调用，跳过学校版 `AUX_001/AUX_002/AUX_003` 与长期记忆；非 TOC 保持原链路完全不变 |
| 会话摘要 | 清洗后的 `session_summary` 序列化后写入既有 `counseling_sessions.session_summary`（字段级加密沿用）；不向家长返回 |

### 2.2 趋势、月报与完整周报

- `TocAssessmentService` 扩展（保持原 `assess` 响应字段兼容）：
  - `trends.weekly[]`（最近 4 周，时间正序）：`weekStart/weekEnd/level/levelLabel/riskEvents/sessions/studentMessages/turns/negativeRatio/maxRiskSnapshot`；
  - `trends.monthly`（30 天）：同口径等级/计数/比例；
  - `trends.comparison`（当前 7 天 vs 前 7 天）：`currentLevel/previousLevel/direction(improving|worsening|stable|insufficient_data)/levelDelta/negativeRatioDelta/riskEventsDelta`；
  - `trends.observationCount`（近 28 天观察条数）；`stats` 增 30 天计数与 `observationCount28d`；
  - 等级判定规则与 §3.2 完全一致（LLM 观察仅富化维度摘要，不改变等级规则）。
- 新增 `TocAssessmentService.weeklyReport` + `GET /api/v1/toc/profiles/{profileId}/assessment/weekly`（`TocAssessmentController`，家庭归属校验）：
  `period{start,end,days:7}`、`highlights[]`（确定性规则）、`interestEvolution{newInterests,ongoingInterests}`、`trends`、既有维度/建议/免责声明；无原始对话。
- 修复 Phase A 韧性维度只读 `coping_skills_used` 未读 `coping_skills` 映射的问题（画像提炼落库字段为后者），补充 fallback。

### 2.3 孩子侧分级处置与模式

- 新增 `TocSupportPolicy`：等级规范化/比较、当轮风险映射（ORANGE→L3 / RED→L4）、会话模式规范化与安全优先覆盖。
- `SessionState` 新增 `tocSupportLevel`、`tocSessionMode`；`ConversationServiceImpl.createSession` 仅 TOC 租户在会话初始化时读取成长观察等级（`TocAssessmentService.levelOf`，失败降级 L0）；Redis 状态重建同样恢复等级。
- `PromptAssemblyService` `TOC_001` 变量新增 `{{support_guidance}}`、模式化 `{{session_mode}}`；L3/L4 下安全优先覆盖 knowledge/story/song 模式说明（不继续知识/故事/儿歌/游戏玩法）。
- 每轮实际支持等级 = max(会话初始等级, 当轮风险：ORANGE→L3，RED 或安全模式→L4)；主链路与冷场暖场链路均注入。
- `CreateSessionRequest` 向后兼容新增可选 `mode`；`ChatController` 仅 mode 非空时调用 5 参 `ConversationService.createSession`（toB 忽略 mode；非法值回落 `companion_chat`）。

### 2.4 家长预警渠道与配置

- `SmsService` 新增 `sendGuardianAlert(phone, levelLabel, message)`（默认委托旧方法保持兼容）。
- `LoggingSmsService`：仅写日志（脱敏手机号、不记录孩子详述）；`TocGuardianAlertService` 改用 `sendGuardianAlert`，ORANGE=`需要重视` / RED=`紧急关注`。
- `AliyunSmsService`：新增 `mindsafe.sms.aliyun.alert-template-code`（`MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE`，模板变量 `level`）；**未配置专用模板时拒绝发送（返回 false，不误用验证码模板）**，启动日志告警。
- `TocAuthService` logging 回显增加开关 `mindsafe.sms.logging.echo-code`（`MINDSAFE_SMS_LOGGING_ECHO_CODE`，默认 true 保持试点联调；设 false 或切 aliyun 不回显）。
- `application.yml` / `deploy/docker-compose.prod.yml` / `deploy/.env.example` 补配置声明（未改远程 `.env` 密钥）。

### 2.5 隐私与稳定性加固

- `MessageSummaryService` TOC 分支跳过学校 `ConversationQualityService`（CBT 质量口径不适用且减少一次 LLM 调用）。
- `TocDataEraser` 补齐：按该孩子 `sessionIds` 删除 `quality_scores`、`model_call_logs`（先于会话删除）；不触碰其他家庭。
- `ConversationRiskProcessor.persistRiskEvent`：TOC 租户 `needsNotify=false`（不再误发学校教师通知/outbox），仅走 `TocGuardianAlertService`；toB 保持 `true`。
- `ConversationServiceImpl.endSession`：先同步更新画像，再通过事务 `afterCommit` 触发异步摘要/观察（无事务同步上下文时立即执行），修复异步线程看不到未提交画像的问题。
- `TocObservationService`：画像不存在时跳过（不创建），防止隐私删除后的异步摘要竞态复活已删除数据。
- `AiConfig`：为 Spring AI 的 RestClient/WebClient 显式配置连接 10s / 读取响应 60s 超时，避免默认 10s 读超时导致非流式辅助调用（观察提炼/摘要/输出审查）误判超时。

---

## 三、实施过程中发现的问题、修复与复测记录

| # | 问题（发现场景） | 根因 | 修复 | 复测结果 |
|---|------------------|------|------|----------|
| 1 | 隐私删除后异步观察仍写入，产生孤立 `student_profiles`（日志时间：删除 14:07:01 后 14:07:06 仍“观察已合并”） | `TocObservationService` 画像缺失时创建空画像；`endSession` 先触发异步摘要再同步写画像/未等事务提交 | 移除创建空画像（缺失即跳过）；`endSession` 改为画像更新后 `afterCommit` 触发；清理已产生的 1 条孤立测试画像 | 连续 `--keep` 检查 + 删除后等待 12s 查询 `orphan_profiles=0`；远程模拟器重跑通过 |
| 2 | `toc_session_observation` 频繁超时（正常会话约 14s，风险会话 >15s），观察未落库 | Spring AI 默认 10s 读超时；`callWithTimeout` 对观察提炼只有 15s；deepseek-v4-pro 结构化观察耗时波动大 | `AiConfig` 显式设置 HTTP 读超时 60s + 连接 10s；观察提炼单独 30s 超时（其他辅助调用仍 15s） | 正常会话 + 风险会话观察均成功合并（日志 `toC 会话观察已合并` ×2，DB `toc_observations` 2 条，无失败日志） |
| 3 | TOC 孩子风险事件仍走学校教师通知链（`RiskEventWriter.write(event, true)`） | Phase A 只追加家长预警，未按租户区分教师通知义务 | TOC `needsNotify=false`（仅家长分级预警），toB 保持 true | 单测 `notifiesTocGuardianAlert` 验证 TOC `write=false` + 预警调用 |
| 4 | 成长观察韧性维度在画像提炼后恒「待了解」 | Phase A 只读 `resilience.coping_skills_used`，画像写入侧是 `coping_skills` 映射 | 兼容读取两者 + 最新观察 `coping_strategies` | 单测 `resilienceReadsCopingSkillsMap` 通过 |
| 5 | TOC 会话仍执行学校 CBT 质量评估（`AUX_003`），且隐私删除未清理 `quality_scores`/`model_call_logs` | Phase A 未区分质量评估链路；`TocDataEraser` 只按 student_user_id 清理 | TOC 跳过学校质量评估；`TocDataEraser` 按 sessionId 补删两表 | `TocDataEraserTest` 覆盖；远程隐私删除后无残留画像/会话/摘要 |
| 6 | 观察/摘要辅助调用偶发超时且 TOC 异步摘要可能看不到画像 | 同上 #1/#2 | 同上 | 远程 UAT 日志核验通过 |

---

## 四、验证与证据

### 4.1 本地自动化回归

- 后端全量单测：`mvn -f backend/pom.xml test` → **BUILD SUCCESS，2600 tests，0 failures / 0 errors / 0 skipped**（新增/扩展：TocObservationServiceTest、TocSupportPolicyTest、TocAssessmentServiceTest、TocAssessmentControllerTest、MessageSummaryServiceTest、PromptAssemblyServiceTest、AliyunSmsServiceTest、TocAuthServiceTest、TocDataEraserTest、TocGuardianAlertServiceTest、ChatControllerTest、ConversationServiceImplTest、ConversationRiskProcessorTest、AiChatServiceImplLlmCallTest、PromptTemplateResourcesIntegrityTest 等）。
- `tests/e2e/toc-device-sim.py` `python3 -m py_compile` 通过。
- parent-h5 未改动，保持 233 测试 + tsc + build 通过基线。

### 4.2 远程 UAT 部署与模拟器

- 远程 `/guju/mindsafe/backend` 同步最新代码，`docker compose build backend` + `up -d backend` 成功，`mindsafe-backend` healthy；无 DB schema 变更（V50 不变）。
- `tests/e2e/toc-device-sim.py --base-url https://yun.gxjugu.com`：
  - **非 keep 全流程：PASS=46 FAIL=0**（含新增 `[8b]` 趋势断言、`[8b2]` 周报模板断言、`[8]` mode=knowledge/非法 mode 回落、`[8c]` RED 风险硬短路 + 评估 L3/L4 + 泛化预警 + 周报反映风险、跨家庭周报拒绝、隐私删除后无残留）。
  - `--keep` 专项验证：日志 `toC 会话观察已合并` ×2、`会话观察摘要已生成` ×2；DB `student_profiles.growth_track.toc_observations` 含 2 条清洗后观察（`emotion/stressors/key_person_roles/coping_strategies/interests`，无原文/无 PII）；`session_summary` 为中性结构化 JSON；随后调用隐私删除接口清理，确认 `orphan_profiles=0`、`active_account=0`。
  - 日志核验：`[SMS-DEV-ONLY][生产环境禁用-家长安全提醒未真实发送] phone=138****xxxx | level=紧急关注 | purpose=toC 儿童陪伴安全提醒`（TOC RED 触发；logging 通道按预期仅日志）。
- 远程接口可达性：`/parent/`、`/parent/toc/login`、`/parent/toc/assessment` 保持 200；`/api/v1/toc/profiles/{id}/assessment`、`/assessment/weekly` 实测 200。

### 4.3 已知非本轮阻塞项（如实登记）

- **voice-service**：镜像构建仍在远程后台进行（pip 依赖下载慢，`build-voice.rc=pending`），尚未启动，`/voice/analyze` 未补测。
- **短信真实通道**：远程仍 `SMS_PROVIDER=logging`；阿里云凭证/签名/专用预警模板尚未提供，`MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE` 未配置时安全提醒不会真实短信发送（按设计 fail-safe）；正式商用前需提供凭证/模板并复核告知同意与预警文案（红线 #7）。
- **parent-h5**：服务端已完成趋势/周报字段与接口，页面暂未展示（本轮按指令仅服务端；后续可迭代前端）。
- **硬件终端**：doing/101 后续待办（HW-001~013）仍暂缓；`mode` 参数已为固件后续显性入口预留服务端接口。
- **CI（首次 push 后观测）**：`Backend Build & Test` 构建与测试本身通过，但后续 `apt-get install postgresql-client-16` 在 runner 上找不到包（exit 100，环境/镜像问题）；`Dependency Vulnerability Scan` 命中 `voice-service/requirements.txt` 的 torch 2.6.0 CVE-2026-24747（修复版本 2.10.0）。两项非本次 102 功能代码引入，建议单独处理 CI 镜像包名/依赖升级评估。
- 既有 Phase A 变更已完成 commit/push（`af86af12..bc0f5878`，13 个原子提交）；Phase B 服务端变更已按原子提交本地提交（待负责人确认后 push；首轮 push 后 CI 观测到上述两项非功能失败）。

---

## 五、后续建议

1. 提供阿里云短信凭证与 toC 家长安全提醒专用模板（变量 `level`），将远程/生产 `SMS_PROVIDER=aliyun` 并设置 `MINDSAFE_SMS_LOGGING_ECHO_CODE=false`。
2. 前端按新响应字段迭代 `/toc/assessment` 页（展示趋势、周报、L2/L3/L4 行动卡）；固件端在 doing/101 恢复时接入 `mode` 与文案。
3. 为异步摘要/观察增加可观测指标（观察提取成功率/耗时/超时降级计数）与 `toc_observations` 的持续质量抽检（抽样人工复核，避免 LLM 标签漂移）。
4. 处理 CI 的 `postgresql-client-16` 包名与 torch CVE 依赖升级评估（升级前验证 voice-service 兼容性）。
