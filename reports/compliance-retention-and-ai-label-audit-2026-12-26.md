# 合规核对：删除权定时清理任务与 AI 生成内容标识（2026-12-26，DOC-146 / COMP-AUDIT-001）

> 任务来源：按负责人「整个项目商用准备」指令及 `design/07_商业化实施合规专题方案.md` §9 两项由 Agent 负责的核对项（「删除权定时清理任务核对」「AI 生成内容标识」）核对现有代码/文档真实状态；本报告只做技术事实核对与缺口登记，**不做合规判断、不擅自改对外文案或提交监管决策**（红线 #7）。
> 范围：只读核对代码/配置/迁移/测试并更新核对记录；代码仅修正过时注释/审计文案（提交 `b5cfcc45`，无行为逻辑变化）；未访问生产/真实数据，未安装依赖，未推送/部署/发布。
> **2026-12-27 更新（COMP-INT-001 / DOC-187）**：§1.2-1「真实 DB 清理与异步审计落库未验证」已由新增集成测试 `DataRetentionCleanupIT`（隔离 PG15 实跑 2/2，负向对照复现失败）补齐：180/365 清理规则、撤回学生声纹/长期记忆/情绪日记优先清理、`DATA_RETENTION_*` 系统级审计（tenant_id NULL）异步落库、`ConsentWithdrawalService` 同意撤回全流程与幂等；cron 定时触发本身与非撤回留存口径/≤15 工作日人工响应仍待确认/运营落地，合规结论不变。详见 `reports/data-retention-cleanup-pg-it-2026-12-27.md`。

## 一、删除权定时清理任务核对（design/07 §4.3 承诺 / §5 / §9）

### 1.1 已核对证据（代码/配置/迁移/测试）

| 承诺点 | 证据 | 核对结果 |
|--------|------|----------|
| 定时任务实际启用 | `backend/counseling-app/src/main/java/com/mindsafe/app/MindSafeApplication.java:17` `@EnableScheduling`；`DataRetentionCleanupJob` `@Scheduled(cron="${mindsafe.security.data-retention.cleanup-cron:0 0 3 * * ?}")` | ✅ 调度启用，每日 03:00 |
| 保留期参数与设计一致（普通 180 天/高风险 365 天） | `backend/counseling-app/src/main/resources/application.yml:158-161`：`normal-session-days: 180`、`high-risk-session-days: 365`、`cleanup-cron: "0 0 3 * * ?"`；Job 构造器 `@Value` 默认值同值 | ✅ 一致（旧 30 天已修正为 180） |
| 普通/高风险清理规则 | `DataRetentionCleanupJob.doCleanup()`：① `message_summaries` `created_at < now-180d` 且 `risk_level < 2` 或为空；② `message_summaries` `created_at < now-365d` 且 `risk_level >= 2`；③ `counseling_sessions` `status=completed`、`risk_level_snapshot < 2` 或为空、`created_at < now-180d`；④ 同表 `status=completed`、`risk_level_snapshot >= 2`、`created_at < now-365d` | ✅ 与设计 180/365 高风险阈值 `risk_level >= 2` 一致 |
| 撤回同意即时处理 | `ConsentWithdrawalService.withdrawConsent`：冻结账号 `status=withdrawn`、删除 `student_profiles`、写 `consent_withdrawal` 留痕、删除旧 `guardian_consent`（R-007）、写 `CONSENT_WITHDRAW` 审计；对话会话/摘要按保留期清理 | ✅ 与 design/09 R-009 口径一致 |
| 撤回学生优先清理（R-009②） | `DataRetentionCleanupJob.cleanupWithdrawnStudentData()`：查 `users.status=withdrawn AND user_type=student`，按 userId IN 集合删除 `voiceprint_embeddings`、`long_term_memories`、`emotion_diaries`；写 `DATA_RETENTION_WITHDRAWAL_CLEANUP` 系统级审计 | ✅ 已实现（此前 `ConsentWithdrawalService` 审计文案与 Job 注释停留在“待支持/无法落库”，已由 `b5cfcc45` 更正） |
| 系统级审计可落库 | `V47__audit_logs_tenant_nullable.sql`：`ALTER TABLE tenant_template.audit_logs ALTER COLUMN tenant_id DROP NOT NULL`；`AuditLogService.log(tenantId=null,...)` 归一化 detail 后插入；Job 三条审计路径（成功/异常/撤回清理）均以 `tenantId=null` 调用 | ✅ 约束已放开；真实异步落库仍需 DB 集成验证（见 1.2） |
| 跨租户系统作用域合法性 | `TenantContextHolder.runAsSystem(this::doCleanup)`；`Deep` 查询与删除均在系统作用域执行 | ✅ 代码路径存在（真实 DB 行为见 1.2） |
| 单元测试覆盖 | `DataRetentionCleanupJobTest` 4 例：成功审计、异常审计、撤回学生清理审计+三表删除调用、无撤回不发撤回审计；`ConsentWithdrawalServiceTest` 覆盖撤回幂等/状态查询；本轮隔离副本 `mvn -o test` 全量 **2633 测试 0 失败（2 skipped）** | ✅ 单测通过（mock，非真实 DB） |

### 1.2 核对发现与未验证边界

1. **真实调度/落库未在本地验证**：本机 Docker daemon 不可用、无可用隔离 PostgreSQL/Redis，本轮未执行真实数据库上的 `DataRetentionCleanupJob` 定时/手动触发与异步审计写入；已有单测为 Mockito 断言，不能替代真实 SQL/DDL/权限/异步线程事务传播验证。→ 需在 CI `backend-build-test`（含 PostgreSQL 服务）或隔离环境做真实清理演练（造过期普通/高风险数据、withdrawn 学生数据，触发 Job 校验删除行数与审计落库）。
2. **非撤回用户的 `emotion_diaries` / 声纹 / 长期记忆留存策略未在清理任务中覆盖**：设计 design/02 留存表将 `emotion_diaries` 列入心理互动域（“默认摘要 180 天/365 天；不留原文”表述针对摘要），design/10 长期记忆采用衰减/归档而非物理清理；当前 Job 仅对 withdrawn 学生删除情绪日记/长期记忆/声纹，非撤回学生的情绪日记等不自动清理。属**产品/合规留存口径待确认项**，未擅自扩大删除范围或改设计。
3. **未完成（非 completed）且超期的会话不会被清理**：当前只清理 `STATUS_COMPLETED` 会话；长期停留 ACTIVE/PAUSED 的历史会话行不会按 180/365 天清理（其 `message_summaries` 会被按时间清理）。是否有僵尸会话需由会话生命周期/数据治理策略确认后再决定，未擅自改动。
4. **多实例重复执行/监控**：调度任务未加分布式锁（删除幂等，重复执行风险为重复删除/日志噪音）；清理结果仅落应用日志+审计日志，无指标/告警阈值；需在运维监控/告警配置中确认是否纳入（商用运维项）。
5. **≤15 工作日人工删除请求响应链路**：代码提供账号撤回/隐私删除接口，但人工受理、工单时限与留痕流程属运营制度，尚未见 SOP 文件；属运营/法务准备项。
6. **本次过时文案修正**：`DataRetentionCleanupJob` 注释与 `ConsentWithdrawalService` 撤回审计详情已更新为 V47 后可落库、撤回优先清理已支持；仅文案/注释变化，隔离副本后端全量 2633 测试通过。

**核对结论（技术）**：定时清理任务的设计承诺（180/365、撤回优先清理声纹/记忆/日记、三类系统级审计、V47 放开 tenant_id）在代码/配置/单测层面已核对成立；真实数据库定时执行与落库仍需集成/演练验证，非撤回数据留存口径与 ≤15 工作日人工响应流程待确认/运营落地。**不据此宣称合规事项已完成或可用于对外合规声明。**

## 二、AI 生成内容标识核对（design/07 §9）

### 2.1 核对范围与方法

对 `frontend/student-h5`、`teacher-web`、`admin-web`、`parent-h5` 的 `src` 与 `firmware/esp32-terminal/main` 搜索「AI 生成/人工智能生成/内容由 AI/生成合成/AI 情绪陪伴助手/AI 助手/标识」等，并阅读 `MessageBubble.tsx`、`ChatRoomHeader.tsx`、`WelcomeGuide.tsx`、`LoginPage.tsx`、`ConsentGate.tsx`、`toc-assessment` 及固件 `board.c`。

### 2.2 已存在的 AI 身份/边界提示

| 位置 | 内容 | 性质 |
|------|------|------|
| `frontend/student-h5/src/components/LoginPage.tsx:107,119,173,177` | “AI 情绪陪伴助手”；“本产品为 AI 情绪陪伴助手，非医疗服务、非专业心理咨询，不能替代面对面专业帮助” | 登录/注册前身份与边界告知 |
| `frontend/student-h5/src/components/ConsentGate.tsx:43,56` | “MindSafe AI 情绪陪伴助手 · 试用版”；“本产品是 AI 情绪陪伴助手，非医疗服务、非专业心理咨询” | 首次同意门禁告知 |
| `frontend/parent-h5/src/pages/toc-assessment/index.tsx:205`（文本源自 `TocAssessmentService.DISCLAIMER`） | “以上为基于陪伴聊天摘要与情绪信号统计的成长观察（非医疗诊断，不能替代专业评估）…” | 家长端成长观察非诊断声明 |
| `frontend/student-h5/src/components/MessageBubble.tsx` | 仅通过 `role === 'assistant'` 区分左右气泡样式/情绪排版与 TTS 按钮，无可见“AI 生成”文字或标识 | 聊天中逐条内容无显式标识 |
| `frontend/student-h5/src/components/ChatRoomHeader.tsx` / `WelcomeGuide.tsx` | 显示波波头像/昵称与功能按钮，无 AI 身份/生成标识 | 聊天页无持续可见 AI 标识 |
| `firmware/esp32-terminal/main/board.c:152,479,519,545,547,555,591,605,618` | 标题/状态显示“波波小伙伴”“波波”“波波正在想…”“波波抱抱你”等拟人化称呼，无 AI 标识 | 硬件终端无 AI 标识 |
| `teacher-web`/`admin-web` 源码搜索 | 未发现“AI 生成/生成合成”等显式标识文案（PromptPage 占位示例“AI 情绪陪伴助手”为管理后台输入占位，非对外内容标识） | 教师/管理端无 AI 生成内容标识 |

### 2.3 缺口与需决策事项（红线 #7，不擅自改文案/交互）

- 现状：AI 身份告知集中在**登录页/首次同意页/家长端成长观察免责声明**；用户进入对话后（student-h5 聊天页、固件终端）并无每条 AI 生成内容或持续可见的显式“AI 生成”标识，教师/管理端对 AI 生成的摘要/评估内容也无显式来源标识。
- 是否/如何满足《人工智能生成合成内容标识办法》《生成式人工智能服务管理暂行办法》等对显式标识的具体适用与措辞（文字、位置、显著性、是否需元数据隐式标识、硬件终端如何展示）属于**负责人+法务决策事项**，本轮只登记事实与选项，不替用户做合规判断：
  - 方案 A：聊天页顶部/输入区持续提示“本服务由 AI 生成内容”，首次进入已有告知门禁（改动最小，需法务确认显著性与文案）；
  - 方案 B：AI 消息气泡增加“AI”徽标/角色署名（如“波波（AI）”）并覆盖固件对应 UI（需产品/设计+法务确认，涉及多端）；
  - 方案 C：对导出/复制内容增加标识与元数据，并在隐私政策/告知同意中同步披露（需法务确认）。
- 上述任一实施前需负责人/法务确认；本轮未修改任何 UI 或固件文案。

## 三、变更文件与记录

| 文件 | 变更 |
|------|------|
| `backend/counseling-service/src/main/java/com/mindsafe/service/retention/DataRetentionCleanupJob.java` | 更新过时的系统级审计“无法落库”注释（V47 已放开 tenant_id） |
| `backend/counseling-service/src/main/java/com/mindsafe/service/consent/ConsentWithdrawalService.java` | 更新撤回审计文案/注释（撤回优先清理已由 Job 支持） |
| `reports/compliance-retention-and-ai-label-audit-2026-12-26.md` | 本报告 |
| `design/07_商业化实施合规专题方案.md` | 更新 §5 删除权行与 §9 两项 Agent 核对项状态（保留未验证/待决策边界） |
| `design/TASK-TRACKER.md`、`design/BEACON.md`、`design/05_系统测试指导.md`、`CHANGELOG.md` | 同步 COMP-AUDIT-001 / DOC-146 记录 |

## 四、限制与不确定性

- 仅完成本地代码/配置/单测核对；未执行真实数据库清理任务、未观察生产调度、未做合规法律意见评估（红线 #7）。
- `design/07 §9` 中 AI 生成内容标识行更新为“已核对、待负责人/法务决策”，不改变发布合规门禁结论；其余外部合规/备案/凭据类阻塞（COMP-001~004/007/008、BIZ-002/003 等）维持未完成，见商用准备报告。
