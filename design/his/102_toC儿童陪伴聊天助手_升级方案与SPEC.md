# doing/102 toC 儿童陪伴聊天助手 · 升级方案与 SPEC

> 创建：2026-12-19 | 状态：✅ 已合并归档（2026-12-26，DOC-149）：Phase A + Phase B（服务端）+ 发布就绪加固（2026-12-20，TOC-007）已实施并部署远程 UAT 验证；最终态已并入主设计文档 01/02/03/05/06/07/08/09/10/12/13/15，外部发布门禁（真实短信凭据/法务口径/加密启用/硬件真机/`report/online` 信任边界）仍按 frozen/60/61、`design/doing/100/101` 与 `reports/commercial-readiness-2026-12-26.md` 跟踪 | 来源：项目负责人 2026-12-19 / 2026-12-20 指令
> 定位：toC 家庭版「波波小伙伴」从**显性心理陪伴/辅导助手**升级为**儿童陪伴聊天助手**（聊天/知识交流/故事儿歌等），
> 在**不显性心理评估**的前提下，通过聊天过程收集信息 → 转化为心理/成长评估结果 → 分级处置与预警；
> 输出内容面向儿童严格合规。**toB 校园版行为不变**（仅 `tenantId == TOC` 分支生效）。
> 关联：`design/doing/100`（终端对话接入/D-08 冻结口径）、`design/doing/101`（硬件终端后续待办，固件文案适配后续随其执行）、`design/his/85`（toC 家庭版）、`design/frozen/89`（TOC-004/005 原冻结归口；本专题经项目负责人 2026-12-19 指令重新纳入 toC 评估/预警范围）。

---

## 一、背景与目标

### 1.1 背景

- 当前 toC 复用 toB 学生对话引擎：`SYS_001` 系统提示词为「校园心理陪伴 AI」「必要时找老师」「学校流程」，
  明显偏校园心理辅导；家长端无 toC 成长/评估结果展示；TOC-004（成长报告）/ TOC-005（家长预警）按 D-08 冻结。
- 项目负责人 2026-12-19 指令：toC 定位转向**儿童陪伴聊天助手**——日常聊天、知识交流、故事/儿歌/歌唱等，
  不显性为心理评估；在陪伴过程中自然收集信息，后台转化为心理评估结果，并按等级采取不同处置与预警；
  全链路输出必须注意儿童对象合规性。

### 1.2 目标（可验证）

1. **定位去心理化（对孩子）**：toC 孩子侧提示词/首会话告知去除「心理辅导/老师/评估」显性表述，改为陪伴聊天伙伴；
   覆盖自由聊天、知识问答、故事/儿歌/歌唱（原创或公有领域，不整段复述受版权保护歌词）、情绪倾诉陪伴。
2. **聊天中自然收集信息（不追问、不设题）**：依赖既有风险识别（关键词硬规则 + 语义分类）与会话摘要/画像提炼，
   不为了评估而追问隐私/创伤细节；后台提取情绪、压力、社交求助、兴趣、韧性等非临床信号。
3. **心理/成长评估结果**：对每个孩子生成结构化「成长观察（非医疗诊断）」——等级 L0~L4 + 多维度摘要 + 建议 + 预警；
   仅基于摘要/统计，**不向家长返回原始对话**。
4. **不同等级不同处置、预警**：
   - 孩子侧：L0/L1 正常陪伴；L2 温和支持；L3 安全优先的安抚/引导找可信大人（不继续知识/歌唱玩法）；
     L4（RED）继续走既有硬短路危机安全回复 + 安全模式。
   - 家长侧：L0 无提醒；L1 仅展示轻微提示；L2 家长端展示「建议关注」卡片；L3 家长端预警 + 监护人短信（经统一 SmsService，试点 logging）；L4 紧急预警 + 短信 + 引导立即陪伴/专业支持；同等级按时间窗去重防骚扰。
5. **儿童输出合规**：不诊断/不治疗/不承诺疗效、不输出危害方法/暴力色情/政治敏感/歧视/恐怖内容、
   不索取真实姓名学校地址电话照片、不诱导「和波波的小秘密」/依赖、不冒充真人、知识不确定不编造、
   歌唱不侵权；安全风险优先级高于一切。

### 1.3 非目标（本轮不做）

- 不做独立 toC 对话引擎/新表结构（KISS/YAGNI，复用既有 tenant_template 数据与引擎；Phase A 无 DB schema 变更）。
- 不做医疗/临床诊断或量表施测（合规红线；量表接线仍冻结）。
- 不做真实歌声合成/伴奏（TTS 仅朗读；歌唱以歌词联想/儿歌创编文本形式）。
- 不改 toB 提示词、toB 教师告警链路与既有风险分级红线。
- 固件端 UI/文案适配随 doing/101 硬件终端任务（2026-12-20 已实施中文 UI/流式字幕/休息与 hug 状态；显式 mode 选择入口仍为 P1/后续，服务端默认 mode 可用）。

---

## 二、深度分析与评估

### 2.1 现状盘点（代码实态）

| 模块 | 现状 | 与目标差距 |
|------|------|-----------|
| 系统提示词 `SYS_001` | `prompts/system/system_student_companion_zh-CN_v1.0.0.md`：校园心理陪伴 AI、找老师、学校流程 | toC 必须切换为陪伴聊天定位 + 家庭边界 |
| Prompt 组装 `PromptAssemblyService` | 固定 `SYS_001 → LANG → GENDER_STYLE → EMO_001 → CBT 指令 → RAG`，无租户分支 | 需 `TOC` 分支：`TOC_001`、家庭告知、弱化 CBT/心理化指令 |
| 首会话告知 `ConfidentialityNotice` | 「学校/老师一般看不到」 | 需 toC 版（家长/可信大人，去老师/咨询表述） |
| 风险识别 `ConversationRiskProcessor` | 关键词硬规则 + 语义分类（只升不降）+ 语音情绪融合 + 风险事件落库 + RED 硬短路/安全模式；ORANGE 锁定安全策略 | 能力强，可复用；缺 TOC 家长侧预警（SMS/评估联动） |
| 摘要/画像 `MessageSummaryService` / `StudentProfileService` / `conversation_insights` | 会话结束异步生成会话摘要、画像增量、关键事件；`student_profiles` 存 6 维 JSONB（无原始对话） | 可作评估数据源；缺 toC 评估聚合与家长展示 |
| toC 家长端 | 已有账号/档案/设备/偏好/隐私控制；无成长观察/预警页 | 需新增评估查询接口 + 家长端「成长观察」页 |
| TOC-004/005 | 冻结（D-08） | 本专题按 2026-12-19 负责人指令解冻 toC 评估/预警需求（限定在非诊断、摘要级） |

### 2.2 方案比较与选型

| 方案 | 内容 | 优点 | 缺点 | 结论 |
|------|------|------|------|------|
| A 仅改提示词 | 替换 toC 系统提示词为陪伴定位 | 最快 | 无评估结果/无分级预警/家长无感知，不满足目标 | 否决 |
| **B 提示词 + 服务端评估聚合 + 分级预警 + 家长端展示（推荐）** | TOC 分支提示词 + 输出合规；新增评估聚合服务（读既有 risk/session/summary/profile 数据，按需计算 L0~L4 与维度）+ 家庭预警服务（ORANGE/RED 短信+去重）+ 家长端成长观察页 | 复用既有引擎与数据，无 schema 变更，toB 零影响，可快速上线验证 | 评估为规则聚合（非 LLM 深层评估），后续可迭代 Phase B | **采纳** |
| C 新建独立 toC 陪伴/评估引擎 | 新表/新对话管线/独立评估模型 | 长期空间大 | 复杂度/合规/工期高，违背 KISS/YAGNI，toB 回归风险 | 否决（Phase B 再评估） |

### 2.3 合规与伦理评估（红线 #7：AI 只提供信息，合规口径需项目负责人/法务确认）

1. **「不显性心理评估」≠ 欺骗**：孩子侧不以「心理测评/辅导」包装，但仍须如实说明是 AI 伙伴、不是医生，
   且**告知家长会看到成长小结、涉及安全会告知大人**；不得承诺「绝对保密」。
2. **监护人同意与隐私**：延续 toC 家长创建档案即留痕 `guardian_consent`（v1.0）；评估结果只给摘要/等级，
   **绝不返回原始对话**；不采集无关 PII（真实姓名/校名/住址/电话/照片），原件脱敏与最小化沿用既有机制。
3. **非医疗诊断**：所有家长端展示必须带「非医疗诊断、不能替代专业评估」声明；不使用疾病标签/疗效承诺；
   L3/L4 仅提示「需要关注/建议寻求专业支持」，不做诊断结论。
4. **儿童内容合规**：防自伤/暴力/色情/恐怖/歧视/政治敏感；防诱导依赖/孤立（「只有波波懂你」「别告诉爸妈」）；
   知识回答适龄、不编造（不确定就说不知道）；歌唱/儿歌不整段复述受版权保护歌词（原创/公有领域/短句引用）。
5. **风险分级安全优先**：L4（RED）沿用既有硬短路安全回复与安全模式（不可被提示词弱化）；
   L3（ORANGE）保持安全优先策略（不继续知识/歌唱玩乐，安抚+引导找可信大人/家长）；预警短信内容泛化、
   不含孩子原话与内部风险类别细节。
6. **待确认事项（监管/法务）**：正式商用前需项目负责人/法务复核告知同意条款、家长预警文案与「评估」对外口径；
   本专题实现保持保守默认（非诊断、可解释、家长可控删除）。

### 2.4 原则应用

- **KISS**：评估采用确定性规则聚合（可单测、无额外 LLM 成本/时延）；提示词用新增模板 + 租户分支。
- **YAGNI**：Phase A 不做新表、不做歌声合成、不做临床量表；只实现当前明确需求。
- **DRY**：复用 `PromptVersionService` 版本路由、`ConversationRiskProcessor`、`SmsService`、`CrisisHotlineProvider`、`TocChildProfileMapper`。
- **SOLID**：`TocAssessmentService`（评估聚合）/`TocGuardianAlertService`（家长预警）/`TocAssessmentController` 各单一职责；提示词组装分支留在 `PromptAssemblyService`。

---

## 三、设计 SPEC（Phase A）

### 3.1 提示词与输出合规

- 新增 `prompts/system/system_toc_companion_zh-CN_v1.0.0.md`（key `TOC_001`）：
  - 角色：波波（小海豚），家庭里的**儿童陪伴聊天伙伴**；一起聊天、聊知识、讲故事/儿歌/接龙/想象游戏；
    孩子难过时温柔陪伴，不贴标签、不做心理评估/心理测评/咨询/诊断。
  - 内部静默观察：聊天中自然留意情绪/兴趣/困扰/安全信号（**不追问、不考试式提问**）；后台由系统汇总成成长观察供家长参考；
    孩子问起要诚实（会记成长小收获告诉爸爸妈妈；涉及安全会告诉大人；不是医生）。
  - 合规红线：不诊断/不治疗/不药物；不危害方法；无暴力色情/恐怖/歧视/政治敏感；不索取真实姓名/学校/住址/电话/照片；
    不诱导秘密/依赖/排斥家长；不冒充人类；知识不确定说不确定；不整段复述受版权保护歌词（可原创/经典公有领域短句）；
    危险实验/医疗建议拒绝并引导问大人。
  - 安全覆盖：发现伤害自己/他人/被伤害信号 → 停止普通聊天与知识/歌唱，安抚并告知会请可信大人/家长一起帮忙。
  - 变量：`{{grade_level}}`、`{{emotion_tag}}`、`{{family_policy}}`、`{{session_mode}}`（`companion_chat`）。
- `PromptTemplateService` 增常量 `KEY_TOC_001`/`TOC_001`；`PromptVersionService.KEY_TO_CLASSPATH` 注册；`TemplateMatrixRegistry` 登记。
- `PromptAssemblyService`：当 `TocTenant.TENANT_ID.equals(tenantId)`：
  - 系统段改用 `TOC_001` 与 `family_policy`（陪伴为主/非显性评估/风险找大人）+ `session_mode=companion_chat`；
  - `LANG/GENDER_STYLE/EMO_001` 保留（情绪策略兼容），`cbt_gate` 变量覆盖为陪伴场景说明；**不注入 CBT 阶段指令**；
  - RAG 知识段保留（支持知识交流）。
- `ConfidentialityNotice.forTocGrade(grade)`：家庭版三句话（陪聊/成长小结给爸妈/危险告诉可信大人），
  `ConversationServiceImpl.createSession` 按 TOC 租户选用。
- `SAF_002` 输出审查提示词增补儿童陪伴检查项（不诊断/不泄评估/版权歌词/危险知识/诱导秘密依赖），对 toB/toC 均安全。

### 3.2 评估模型（TocAssessmentService）

- 数据源（全部既有表，`tenant_id=TOC AND student_user_id/user_id=profileId`，系统作用域 + 显式条件）：
  - `risk_events`（近 7 天）：最高等级、各等级次数、类别；
  - `counseling_sessions`（近 14 天）：会话数、最高 risk snapshot、入场情绪；
  - `message_summaries`（近 7 天，学生侧）：负面情绪占比、涉风险消息数（**发布就绪加固 2026-12-20**：TOC 的 `emotion_label` 仅取本轮有效语音情绪（置信度 > 0.6），缺省 `neutral`，不再复制会话入场情绪——避免设备端保守映射 `neutral→nervous` 时 5 条正常消息即误报 L2；toB 语义不变）；
  - `student_profiles`：emotion_baseline / resilience / social_graph / personality_traits（JSONB，缺失容忍）；
  - 不使用/不返回原始对话文本。
- 等级规则（L0~L4，可解释）：

| 等级 | 判定（7 天窗口，优先级从高到低） | 含义 |
|------|----------------------------------|------|
| L4 紧急关注 | 存在 RED 风险事件（severity≥3） | 安全危机信号 |
| L3 需要重视 | 存在 ORANGE 风险事件（severity≥2） | 需家长/成人及时关注 |
| L2 建议关注 | YELLOW 风险事件 ≥2 次，或学生消息负面情绪占比 ≥60%（消息数≥5） | 持续情绪压力 |
| L1 轻松关注 | YELLOW 事件 =1，或负面占比 ≥40%（消息数≥5），或近期会话有风险快照=1 | 轻微波动 |
| L0 平稳成长 | 其余（含新档案无数据） | 状态平稳 |

- 响应结构（`GET /api/v1/toc/profiles/{profileId}/assessment`，ROLE_TOC_PARENT + 家庭归属校验）：
  ```json
  { "profileId": "...", "nickname": "...", "level": "L2", "levelLabel": "建议关注",
    "summary": "...", "dimensions": [
      {"key":"emotion","label":"情绪状态","status":"有波动","detail":"近 7 天有些低落/紧张表达"},
      {"key":"stress","label":"压力与适应","status":"...","detail":"..."},
      {"key":"social","label":"社交与求助","status":"...","detail":"..."},
      {"key":"resilience","label":"内在力量","status":"...","detail":"..."},
      {"key":"interests","label":"兴趣与好奇心","status":"...","detail":"..."}
    ],
    "alerts": [{"level":"L2","title":"近期情绪有些波动","message":"建议多陪伴孩子聊聊天","createdAt":"..."}],
    "suggestions": ["..."], "disclaimer": "以上为基于陪伴聊天摘要的成长观察（非医疗诊断，不能替代专业评估）",
    "dataWindowDays": 7, "generatedAt": "..." }
  ```
- 维度摘要仅用概括性文案（如「开心/难过/紧张」统计、风险类别泛化标签），绝不返回孩子原话/姓名/学校。

### 3.3 分级处置与预警

| 等级 | 孩子侧对话处置 | 家长端/预警 | 备注 |
|------|----------------|-------------|------|
| L0 | 正常陪伴聊天/知识/故事/儿歌/歌唱 | 正常展示平稳 | — |
| L1 | 正常陪伴，略微温柔关注 | 家长端轻微提示，无短信 | — |
| L2 | 温和支持、降低难度/情绪接纳 | 家长端「建议关注」提示卡 | 可选提示孩子休息 |
| L3 | 安全优先安抚策略（既有 ORANGE 编排锁定），不推进知识/歌唱；鼓励找可信大人 | 家长端预警卡 + 监护人短信（SmsService，1 小时同级去重；内容泛化不含原话） | 审计记录（可选） |
| L4 | 既有 RED 硬短路安全文案 + 安全模式（escalated） | 家长端紧急预警 + 短信（谨慎措辞，含立即陪伴/专业支持/热线提示）+ 保持人工介入原则 | 安全红线不可弱化 |

- 家长预警服务 `TocGuardianAlertService`：在 `ConversationRiskProcessor.persistRiskEvent` 风险事件落库后对 TOC 租户 ORANGE/RED 调用；
  失败仅记告警日志，不阻断风险落库与安全回复；Redis 去重键 `toc:guardian-alert:{profileId}:{levelSeverity}`（TTL 1h 滚动窗口，fail-open；**发布就绪加固 2026-12-20**：原拼接 `yyyyMMddHH` 在整点边界 1 分钟内会重复发送，且发送失败仍占满 1h 静默丢预警；现改为滚动 1h 键，发送失败/档案缺失释放去重键供后续事件重试）；
  手机号来自 `toc_family_accounts.phone`（FieldEncryptionService 解密）；文案不含孩子原话/内部类别。
- 既有 RED 硬短路/安全模式、ORANGE 风险编排锁定策略保持；toB 教师通知链路不变。

### 3.4 家长端（parent-h5）

- 新增「成长观察」页（`pages/toc-assessment/index`，路由 `/toc/assessment`）：展示孩子等级、摘要、维度、提醒、建议与免责声明；**2026-12-20 TOC-UP-008 补齐**近 4 周变化（周对比/4 周桶/30 天月报/观察条数）与「本周成长周报」（周期/highlights/兴趣演变），周报失败局部降级；
  从档案页每个孩子的「成长观察」入口进入；文案去心理学术语（不使用「心理评估/诊断」作为标题，统一「成长观察」）。
- 新端点常量 `tocAssessment`（`/api/v1/toc/profiles/{profileId}/assessment`, GET）与 `tocAssessmentWeekly`（`/weekly`, GET），服务层 `getTocAssessment(profileId)` / `getTocAssessmentWeekly(profileId)`。
- 无原始对话展示；L3/L4 显示醒目但不恐吓的家长行动建议。

### 3.5 验收标准（EARS，Phase A）

- AC-COMP-01：While `tenantId=TOC`, when 孩子发消息, the system shall 使用 `TOC_001`（陪伴聊天定位、家庭政策、companion_chat），且不注入 CBT 阶段指令。
- AC-COMP-02：While `tenantId!=TOC`, when 任一 toB 会话运行, the system shall 行为与提示词保持原样（零回归）。
- AC-COMP-03：When 孩子首次开启会话, the system shall 注入 toC 家庭版告知（不出现「心理老师/学校流程」，说明成长小结给爸妈/危险会告诉大人）。
- AC-COMP-04：When 家长查询孩子成长观察, the system shall 返回 L0~L4 等级、维度摘要、建议、预警与免责声明，且不包含原始对话文本。
- AC-COMP-05：When 跨家庭家长查询他孩成长观察, the system shall 拒绝（404/403）。
- AC-COMP-06：When toC 风险事件达到 ORANGE/RED, the system shall 触发一次去重后的监护人预警（SmsService），且预警失败不影响风险落库与孩子安全回复。
- AC-COMP-07：When 孩子输入自伤/危险/越界内容, the system shall 保持既有安全分级/硬短路与输出过滤，并在提示词层明确禁止诊断、危险内容、PII 索取、诱导秘密、版权整段歌词。
- AC-COMP-08：When 回归测试运行, 后端全量单测 + parent-h5 测试/类型检查/构建全绿。

---

## 四、执行计划与任务（ticket 登记见 TASK-TRACKER §三十九）

### Phase A（本轮立即实施）

| 编号 | 任务 | 归属 | 交付 |
|------|------|------|------|
| TOC-UP-001 | 新增 `TOC_001` 模板 + Prompt 常量/版本/矩阵注册 + `PromptAssemblyService` TOC 分支 + 首会话 toC 告知 + SAF_002 合规检查增补 + 单测 | 后端 | 提示词/组装单测 |
| TOC-UP-002 | `TocAssessmentService` 评估聚合（L0~L4 + 维度 + 建议） + `TocAssessmentController`（归属校验）+ 单测 | 后端 | 评估 API + 单测 |
| TOC-UP-003 | `TocGuardianAlertService` 家长分级预警（ORANGE/RED SmsService + Redis 去重）+ 风险处理器接线 + 单测 | 后端 | 预警服务 + 单测 |
| TOC-UP-004 | parent-h5「成长观察」页 + 档案页入口 + 端点常量/服务/测试 | 前端 | 页面 + 测试 |
| TOC-UP-005 | 设备模拟器增加评估/预警断言；本地全量回归 + 远程部署复测 | 全量 | 测试报告/远程验证 |

### Phase B（后续迭代，视 Phase A 上线效果与负责人决策）

- 会话级 toC 专属 LLM 观察提炼（`AUX_TOC_001`，结构化非临床信号，写入既有 profile/摘要，不新增原始对话存储）；
- 更细维度趋势（周/月）、成长观察历史对比；知识/歌唱模式显性化入口（前端/固件）；
- 家长预警渠道配置（SMS aliyun 凭证接入，日志回显关闭）；TOC-004 完整周报模板融合；
- 固件端文案/交互适配（并入 doing/101 硬件终端；2026-12-20 已实施中文 UI/字幕/rest/hug，显式 mode 入口随后续）。

### 风险与缓解

| 风险 | 影响 | 缓解 |
|------|------|------|
| 「不显性评估」被理解为隐瞒/欺骗 | 合规与信任风险 | 孩子问起如实回答；家长端同意/告知/隐私删除沿用；文档标注需负责人/法务复核 |
| 等级误判/评估被当作诊断 | 家长焦虑/合规 | 非诊断免责声明；仅规则聚合 + 可解释维度；L3/L4 引导专业支持而非下结论 |
| 预警短信骚扰 | 家长体验 | 同等级 1h Redis 去重；仅 ORANGE/RED；内容泛化 |
| toB 提示词/风险链路回归 | 学校业务受影响 | 全部改动按 `TocTenant.TENANT_ID` 分支；toB 测试全量回归 |
| 版权/不适宜知识输出 | 儿童合规风险 | SYS_TOC 明令 + SAF_002 输出审查增补 + 既有 Layer1 过滤 |

---

## 四bis、Phase A 实施结果（2026-12-19）

| 任务 | 实施内容 | 状态 |
|------|----------|------|
| TOC-UP-001 | 新增 `SYS_TOC_001` 提示词文件（key `TOC_001`/`prompts/system/system_toc_companion_zh-CN_v1.0.0.md`）；`PromptTemplateService.KEY_SYS_TOC_001`/`SYS_TOC_001`；`PromptVersionService.KEY_TO_CLASSPATH` + `TemplateMatrixRegistry`（矩阵 14→15，版本名 `TOC_001_zh-CN_v1.0.0`）；`PromptAssemblyService` TOC 租户分支（SYS_TOC_001 + family_policy + companion_chat + cbt_gate 覆盖 + 不注入 CBT 阶段指令，toB 零变化）；`ConfidentialityNotice.forTocGrade` + `ConversationServiceImpl.createSession` TOC 分支；`SAF_002` 增补儿童陪伴合规检查项第 9 条 | ✅ 后端单测通过 |
| TOC-UP-002 | `TocAssessmentService`（L0~L4 规则聚合 + 5 维度 + 建议/预警/免责声明，无原始对话、无 schema 变更）+ `TocFamilyService.getOwnedProfile` + `TocAssessmentController` `GET /api/v1/toc/profiles/{profileId}/assessment` | ✅ 单测 + 远程模拟器验证 |
| TOC-UP-003 | `TocGuardianAlertService`（仅 TOC ORANGE/RED、SmsService 泛化文案、Redis 1h 同等级去重 fail-open、异常不阻断）；`ConversationRiskProcessor.persistRiskEvent` 接线（try/catch 忽略失败） | ✅ 单测通过 |
| TOC-UP-004 | parent-h5 新增 `/toc/assessment`「成长观察」页 + services/endpoints（`tocAssessment`）+ 档案页每个孩子「成长观察」入口 + 路由映射与测试 | ✅ 233 测试 + tsc + 构建通过 |
| TOC-UP-005 | `tests/e2e/toc-device-sim.py` 增加评估端点与跨家庭查询拒绝断言；远程 UAT 全流程模拟器 **PASS=35 FAIL=0**；数据库确认 TOC 会话 `prompt_version=TOC_001:v0:classpath`、首会话告知为 toC 家庭版 | ✅ 已远程验证 |

**验证基线**：后端全量单测 **2567** 全绿（0 failures/errors/skipped）；parent-h5 **233** 测试全绿 + `tsc --noEmit` + 生产构建通过；远程 UAT（`https://yun.gxjugu.com`，独立项目 `mindsafe` 新库 V1→V50）部署验证通过。

**遗留/阻塞（已如实登记）**：
- ~~远程真实 LLM 回复暂不可用~~ → **已解决（2026-12-19）**：项目负责人通过安全卡片提供有效 DeepSeek API Key，已安全写入远程 `/guju/mindsafe/deploy/.env`（600，仅更新 `LLM_PRIMARY_API_KEY`，不回显/不进代码日志）并重建 backend；`toc-device-sim.py` 复测 **PASS=35 FAIL=0**，「AI 回复为真实模型输出（非降级话术）」断言通过（`LLM_PRIMARY_MODEL=deepseek-v4-pro`）。DashScope 备用链路保留。
- voice-service Docker 镜像远程构建中（apt/pip 网络较慢），尚未启动容器；`/voice/analyze` 语音转写待镜像完成后补测。
- ~~完整周报/成长报告模板（TOC-004 Phase B）与歌唱/知识显性模式、会话级 LLM 观察提炼留待 Phase B~~ → **已由 2026-12-19 Phase B 服务端实施（见 §四quater / TOC-UP-006）**：`AUX_TOC_001` 观察提炼、趋势/月报/完整周报接口、`mode` 显性模式服务端参数、家长预警渠道与隐私加固均落地；固件 P0 已实现中文 UI/流式字幕/休息/hug（2026-12-20 doing/101 首次编译通过）；显式 mode 入口与真机 E2E 待后续/连接硬件。

---

## 四ter、Phase B 设计细化（服务端，2026-12-19 启动）

> 目标：按项目负责人 2026-12-19「全面实施 102」指令，完成 TOC-UP-006 的**服务端**范围。仍坚持 KISS/YAGNI：不新增数据库表/列、不返回原始对话、不改变 toB 行为；LLM 观察仅作非临床摘要信号，等级判定仍由确定性规则负责。前端展示/固件显式 mode 入口随后续前端/硬件迭代；硬件终端 P0 已支持中文 UI/字幕/休息/hug（doing/101 2026-12-20 首次编译通过，真机待硬件）。

### B1. 会话级 toC 观察提炼（AUX_TOC_001）

- 新增提示词 `prompts/aux/toc_session_observation_zh-CN_v1.0.0.md`，常量 `PromptTemplateService.AUX_TOC_001`。
- 输入：会话摘要文本（既有 `MessageSummaryService` 解密拼装，非新增原始存储）；输出严格 JSON：
  - `session_summary`：`main_topic`（固定枚举）、`emotion_tone`（固定枚举）、`summary`（≤60 字中性概述，不含原话/姓名/校名/地址/联系方式）、`topics`（固定枚举数组）；
  - `observation`：`emotion`（dominant 固定枚举 + positive/negative 计数）、`stressors`（固定枚举数组）、`help_seeking`（0~1）、`key_person_roles`（固定角色码）、`self_efficacy`（0~1）、`coping_strategies`（固定枚举数组）、`interests`（≤4 个泛化兴趣短标签）。
- 服务端 `TocObservationService` 对输出做白名单/长度/数值范围清洗后：
  - 将 `session_summary` 序列化为既有 `counseling_sessions.session_summary`（沿用字段级加密，内部留档，不向家长返回）；
  - 将清洗后的观察条目追加到既有 `student_profiles.growth_track.toc_observations`（最多保留最近 20 条，仅日期/枚举/数值/泛化标签，不存原文）；
  - 合并既有画像维度：`personality_traits.dominant_interests`（并集≤8）、`resilience.self_efficacy`/`coping_skills_used`、`social_graph.help_seeking`，带 `_meta` 元数据（provenance=`toc_observation`）；无画像时创建空画像后合并（不新增表结构）。
- `MessageSummaryService.generateSummaryAsync`：TOC 租户走 AUX_TOC_001 单次调用（替代 AUX_001 学校摘要 + AUX_002 学校画像提炼 + AUX_003 学校质量评估），跳过 `ConversationQualityService`（学校 CBT 质量口径不适用），不写 `long_term_memories`；非 TOC 保持原链路零变化。LLM 失败/JSON 非法静默降级，不影响摘要落库与对话。

### B2. 趋势与历史对比（无新表）

- `TocAssessmentService` 响应新增 `trends`：
  - `weekly[]`：按 7 天分桶最近 4 周（时间正序），每桶 `weekStart/weekEnd/level/levelLabel/riskEvents/sessions/studentMessages/negativeRatio/maxRiskSnapshot`；
  - `monthly`：近 30 天同口径统计与等级；
  - `comparison`：最近 7 天桶 vs 前 7 天桶：`currentLevel/previousLevel/direction(improving|worsening|stable|insufficient_data)/levelDelta/negativeRatioDelta/riskEventsDelta`；**发布就绪加固 2026-12-20**：同等级时按风险事件变化或负面占比变化（阈值 ±0.10）判定 worsening/improving，避免「情绪明显变差但未跨档」显示 stable；
  - `observationCount`：近 28 天观察条目数。
- 等级规则与 §3.2 完全一致（确定性规则）；趋势/月报只返回计数、比例与等级，不返回任何原话、风险原类别细节或 PII。
- `dimensions` 兼容既有结构；韧性维度兼容读取 `coping_skills` 映射（修复 Phase A 仅读 `coping_skills_used` 导致画像提炼后维度恒「待了解」的问题）。

### B3. 完整周报模板（TOC-004 融合）

- 新增 `GET /api/v1/toc/profiles/{profileId}/assessment/weekly`（ROLE_TOC_PARENT + 家庭归属校验），返回：
  `profileId/nickname/period{start,end,days:7}/level/levelLabel/summary/dimensions/alerts/suggestions/highlights[]/interestEvolution{newInterests,ongoingInterests}/trends/disclaimer/generatedAt`；`highlights` 为确定性模板摘要（聊天次数/主要兴趣/信号提示/周对比），全部非医疗诊断、无原始对话。

### B4. 孩子侧分级处置与会话模式

- `SessionState` 新增 `tocSupportLevel`（L0~L4）与 `tocSessionMode`；`ConversationServiceImpl.createSession` 仅在 TOC 租户按当前成长观察等级初始化（失败降级 L0，不阻塞会话）。
- 每轮实际支持等级 = max(会话初始等级, 当轮风险映射：ORANGE→L3 / RED 或安全模式→L4)；`PromptAssemblyService` 在 `TOC_001` 注入 `{{support_guidance}}`：
  - L0/L1 正常陪伴；L2 温和支持（放慢、接纳、不追问/不训练）；L3/L4 安全优先（不继续知识/儿歌/游戏，鼓励找可信大人；L4 仍由既有 RED 硬短路/安全模式兜底）。
- 创建会话支持可选 `mode`（`companion_chat|story|knowledge|song`，缺省 `companion_chat`，非法回退 `companion_chat`；toB 忽略）：`CreateSessionRequest` 向后兼容新增 `mode`，SessionState 保存，`TOC_001` 的 `{{session_mode}}` 注入对应模式说明；L3/L4 下模式说明不得削弱安全优先。知识/歌唱仍不产生真实歌声合成。

### B5. 家长预警渠道与配置

- `SmsService` 增加 `sendGuardianAlert(phone, levelLabel, message)`（默认委托旧方法，保持兼容）：
  - `LoggingSmsService`：仅写日志（脱敏手机号），不真实发送；
  - `AliyunSmsService`：使用专用模板 `MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE`（配置项 `mindsafe.sms.aliyun.alert-template-code`，模板参数 `level`）；未配置专用模板时不误发验证码模板，记录错误并返回 false（安全失败）。
- `mindsafe.sms.logging.echo-code`（`MINDSAFE_SMS_LOGGING_ECHO_CODE`，默认 true 保持试点联调；商用/切换真实短信后应设 false 或切 aliyun）控制 logging 模式是否回显验证码。
- `TocGuardianAlertService` 改用 `sendGuardianAlert`，文案/去重/失败不阻断语义不变。

### B6. 隐私擦除与数据最小化加固

- TOC 会话跳过学校质量评估后，`TocDataEraser` 仍扩展覆盖既有 `quality_scores` 与 `model_call_logs`（按该孩子 sessionIds 删除，先于会话删除），保证历史数据与审计日志清理完整；不新增表。
- 观察提炼输出经白名单清洗才落库；不保存原始对话正文到新字段。

### B7. Phase B 验收标准（EARS）

- AC-COMP-B01：While `tenantId=TOC`, when 会话结束摘要生成, the system shall 调用 `AUX_TOC_001` 一次、清洗后写入既有 profile `toc_observations` 与加密 `session_summary`，且不调用学校版 AUX_001/AUX_002/AUX_003/长期记忆提炼。
- AC-COMP-B02：While `tenantId!=TOC`, when 会话结束, the system shall 保持原 AUX_001+AUX_002+质量评估链路零回归。
- AC-COMP-B03：When 家长查询成长观察, the system shall 返回 `trends`（4 周分桶 + 30 天月报 + 前 7 天对比）与既有字段，且不包含原始对话/风险原类别细节。
- AC-COMP-B04：When 家长查询成长观察周报, the system shall 返回完整周报模板（period/highlights/interestEvolution/trends/免责声明），跨家庭请求被拒。
- AC-COMP-B05：When TOC 孩子创建会话, the system shall 按 L0~L4 注入对应 `support_guidance`；L2 温和支持、L3/L4 安全优先；ORANGE/RED 当轮即时覆盖最高等级；L4 仍硬短路。
- AC-COMP-B06：When TOC 会话指定 `mode=knowledge|song|story|companion_chat`, the system shall 仅在 TOC 提示词注入对应模式说明；非法值回落默认；toB 不受影响。
- AC-COMP-B07：When TOC 触发 ORANGE/RED, the system shall 通过 `SmsService.sendGuardianAlert` 发送（logging 仅日志 / aliyun 仅专用模板且未配置时不误发），去重与失败降级不变。
- AC-COMP-B08：When 隐私删除 TOC 孩子, the system shall 同时清理 quality_scores/model_call_logs（按 sessionId）且不触碰其他家庭数据；后端全量单测 + 模拟器 + 远程 UAT 全绿。

---

## 四quater、Phase B 实施结果与远程验证（2026-12-19，TOC-UP-006 服务端部分）

> 详细优化报告与问题复盘见 `reports/toc-phase-b-2026-12-19.md`。

| 范围 | 实施内容 | 状态 |
|------|----------|------|
| 会话观察提炼 | `AUX_TOC_001` 提示词 + `AiChatService.extractTocSessionObservation` + `TocObservationService`（白名单/长度/数值清洗；写既有 `growth_track.toc_observations` ≤20 条；合并画像维度 + `_meta`；无新增表/原文）；`MessageSummaryService` TOC 分支单次调用，跳过学校 AUX_001/002/003 与长期记忆；toB 链路不变 | ✅ |
| 趋势/月报/周报 | `TocAssessmentService` 新增 `trends`（4 周桶 + 30 天月报 + 前 7 天对比 + observationCount）与 `weeklyReport`（period/highlights/interestEvolution）；`GET /api/v1/toc/profiles/{profileId}/assessment/weekly`；韧性维度兼容 `coping_skills` 映射 | ✅ |
| 分级处置/模式 | `TocSupportPolicy` + `SessionState.tocSupportLevel/tocSessionMode` + `ConversationServiceImpl` 会话初始化/Redis 重建恢复支持等级 + 当轮 ORANGE→L3 / RED/安全模式→L4 覆盖；`PromptAssemblyService` 注入 `support_guidance` 与模式说明（L3/L4 安全优先覆盖玩法模式）；`CreateSessionRequest.mode` 可选，toB 忽略、非法回落 `companion_chat` | ✅ |
| 预警渠道 | `SmsService.sendGuardianAlert`；Logging 仅日志；Aliyun 专用模板 `MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE`（未配置拒绝误发）；`MINDSAFE_SMS_LOGGING_ECHO_CODE` 回显开关；`TocGuardianAlertService` 接入 | ✅（真实短信凭证/模板待负责人提供） |
| 隐私/稳定性 | TOC 跳过学校质量评估；`TocDataEraser` 按 sessionId 补删 `quality_scores`/`model_call_logs`；TOC 风险事件 `RiskEventWriter.write(false)` 不再误发教师通知；`endSession` afterCommit 触发异步摘要 + 画像更新前置；观察服务画像缺失不重建（防隐私删除竞态复活）；`AiConfig` HTTP 读超时 60s + 观察辅助调用 30s | ✅ |

**验证结果**：后端全量单测 **2600 全绿**（0 failures/errors/skipped）；`tests/e2e/toc-device-sim.py` 远程 UAT **PASS=46 FAIL=0**（含趋势/周报/mode/RED 风险场景/跨家庭周报拒绝/隐私删除后无残留）；`--keep` 专项核验观察提炼写入 DB（2 条清洗后观察，无原文）+ 隐私删除后 `orphan_profiles=0`；远程 backend healthy（无 schema 变更）。

**过程中发现并修复的问题**：① 隐私删除后异步观察重建孤立画像（改画像缺失跳过 + afterCommit，清理孤立测试行并复测 0）；② Spring AI 默认 10s 读超时 + 观察 15s 超时导致提炼失败（改 60s 读超时 + 30s 观察超时，正常/风险会话观察均成功）；③ TOC 风险事件误走学校教师通知（改 TOC needsNotify=false）；④ 韧性维度未读 `coping_skills` 映射；⑤ 质量评估/擦除覆盖缺口均已修复并测试。

**剩余（非本轮服务端范围）**：~~voice-service 镜像构建中~~ → **2026-12-20 已启动 healthy 并完成 `/voice/analyze` 真实 ASR/SER 验证**；阿里云短信凭证/专用模板待提供；~~parent-h5 新趋势/周报展示待前端迭代~~ → **2026-12-20 TOC-UP-008（DOC-136）已补齐**；固件 P0 已支持中文 UI/流式字幕/休息/hug（doing/101 2026-12-20 首次编译通过；显式 mode 入口与真机 E2E 待后续/连接硬件）；CI 两项既有失败已于 2026-12-20 授权修复并 CI 全绿（DOC-135，run 50627655671：ubuntu-24.04 固定 + torch/torchaudio 2.10.0+cpu + frontend overrides + 镜像源 ARG；报告 `reports/ci-remediation-2026-12-20.md`）。

---

## 四quinquies、发布就绪加固与多场景验证（2026-12-20，TOC-UP-007）

> 来源：项目负责人 2026-12-20 指令（推送后深度分析 2C 整体方案与代码实现，全面测试分析、迭代完善服务端代码、多场景模拟测试，使 2C 具备正式发布测试条件并为硬件终端联调做准备）。本轮无 DB schema 变更、toB 行为不变（仅 TOC 分支/共享安全加固按租户区分）；详细报告见 `reports/toc-release-readiness-2026-12-20.md`。

### 发现并修复的问题（均在当前轮次闭环）

| # | 问题（实测/审计发现） | 修复 |
|---|------------------------|------|
| 1 | 隐私删除后家庭账号 DISABLED，但旧 refreshToken 仍可换新 accessToken，甚至可继续创建新孩子档案（实测复现） | `TocAccountGuard` + `AuthController.refresh` 对 `toc_parent` 校验账号 ACTIVE；`JwtAuthenticationFilter` 对 `toc_parent` 校验账号状态并仅允许 `/api/v1/toc/**`、`/api/v1/auth/**` 路径 |
| 2 | 孩子档案/隐私删除后，已签发孩子 accessToken（2h）仍被视为已认证（实测旧 token 访问接口仍进入业务层，产生 500） | `JwtAuthenticationFilter` 对 TOC 租户 student token 校验影子用户存在/ACTIVE/userType=student；删除后立即 401 |
| 3 | 隐私删除仅清 DB，Redis `chat:memory` 仍含对话原文、`session:state` 含会话个人信息（2h TTL）、usage/预警去重键残留（实测复现） | `TocDataEraser` 同步删除该孩子 session 的 chat memory/session state/nudge 键、当日/前日 usage 键与预警去重键（Redis 异常仅告警不阻断 DB 擦除） |
| 4 | 隐私删除/解绑后 `device_preferences` 残留，匿名 `config/pull` 或下一家庭可拉到旧偏好（实测复现跨家庭泄漏） | `DevicePreferenceService.preferencesForPull` 改为 `deviceCode + ACTIVE 家庭` 双条件；`DeviceService.pullConfig` 仅在设备 `ONLINE_BOUND` 且存在 ACTIVE FAMILY 绑定时下发；`TocDeviceService.unbind` 与 `TocPrivacyService.deleteAllData` 清理偏好 |
| 5 | TOC 输出安全事件（`output_filter`/`output_review`）仍触发学校教师通知，并会被成长观察计为 RED/ORANGE 导致孩子被误判 L3/L4 | `OutputSafetyReporterImpl` 对 TOC 输出安全事件 `needsNotify=false`（仅内部留痕）；`TocAssessmentService` 聚合排除 `detected_by in (output_filter, output_review)` 的系统事件 |
| 6 | TOC 消息摘要把会话入场情绪复制到每条消息；设备端按保守策略把中性映射为 `nervous`（负面），5 条正常消息即可能触发成长观察 L2 负面占比误报 | `ConversationServiceImpl.resolveSummaryEmotionLabel`：TOC 仅采用本轮有效语音情绪（置信度>0.6），缺省 `neutral`；toB 保持会话情绪标签 |
| 7 | 家长预警去重键按小时拼接导致整点边界可能 1 分钟内重复；短信发送失败仍占用去重键 1h 静默丢预警 | 去重键改为 `toc:guardian-alert:{profileId}:{severity}` 滚动 1h；发送失败/异常/档案缺失时释放去重键供后续重试 |
| 8 | 设备 HMAC 签名校验未消费 nonce（LOG/ENFORCE 下 ±5min 内可重放） | `DeviceSecurityService` 使用 Redis `device:nonce:{deviceCode}:{nonce}` 10 分钟一次性缓存（Redis 异常 fail-open 并告警） |
| 9 | 孩子档案/偏好入参无边界校验（超长昵称/兴趣/偏好、非法年龄/性别、空请求体等导致 DB 500 或静默清空） | `TocFamilyService` 校验昵称≤50、年龄 1-18、性别枚举、兴趣≤500、更新类型错误 400；`DevicePreferenceService` 校验音色≤32/对话偏好≤64；`TocDeviceController.bind` 改类型化 `BindRequest`；TOC 控制器空请求体显式 400；`GlobalExceptionHandler` 补 406 处理（不再 500） |
| 10 | 验证码校验无失败次数限制、login/register 未校验手机号格式、并发重复注册唯一约束落 500 | `TocAuthService` 统一手机号校验；同一验证码失败 5 次锁定并失效；重复注册捕获 `DuplicateKeyException` 转 400 |
| 11 | 成长观察同等级周对比只看等级差；社交维度风险类别大小写敏感；输出安全事件污染等级 | 同等级按风险/负面占比变化判定 direction；风险类别统一小写；评估聚合过滤输出安全事件 |
| 12 | 解绑/隐私删除后 `pullConfig` 若存在残留 ACTIVE 绑定仍可能匿名下发 children | `pullConfig` 仅 `ONLINE_BOUND + ACTIVE FAMILY 绑定` 时下发 children/preferences |

### 多场景验证结果（2026-12-20）

- 本地后端全量单测：**2631 tests，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（新增 `TocAccountGuardTest` 及既有 Toc/Device/Auth/Assessment/Safety 测试扩展）。
- 远程 UAT（https://yun.gxjugu.com，无 schema 变更，重建 backend healthy；`voice-service` 已启动 healthy，`ASR=dashscope + SER=emotion2vec+`；**2026-12-20 voice-service 镜像已升级 torch/torchaudio 2.10.0+cpu 并验证 healthy/真实 WAV analyze 200**）：
  - 增强版 `tests/e2e/toc-device-sim.py --wav <16k_mono.wav>`：**PASS=64 FAIL=0**；新增覆盖：错误验证码/档案边界参数/偏好超长参数 400、多孩 `config/pull`（2 孩）与未传 profileId 要求选择、孩子 token 访问家长端点 403、家长 token 访问学生对话 401、续期错误签名/重放 401、隐私删除后旧家长/孩子 token 立即 401、旧 refreshToken 刷新 401、删除后 `config/pull` 无 children/无残留偏好；`voice/analyze` 真实 ASR 返回非空文本（text_len=13）+ emotion，TTS 音频 200、SSE 真实模型回复。
  - 专项核验：隐私删除后 DB（users/profiles/sessions/risk/toc_profiles/active_accounts/device_preferences）相关计数 0，Redis `chat:memory`/`session:state`/`usage:time`/`toc:guardian-alert` 残留 0（仅 1 分钟以内 `ratelimit` 瞬态键自然过期）。
  - UAT 遗留测试账号清理：通过修复后的隐私删除 API 清理 12 个历史 ACTIVE 合成测试账号（全部返回成功）；TOC 租户业务表计数清零。

### 登记为剩余发布门禁（需负责人/后续决策，不在本轮擅自变更）

- 真实阿里云短信凭证与专用预警模板（含法务复核告知/预警/非诊断口径，红线 #7）；远程 UAT 仍 `SMS_PROVIDER=logging`、`ENCRYPTION_ENABLED=false`（商业化前需评估开启加密与数据迁移方案）。
- ~~parent-h5 尚未展示新 `trends`/周报字段~~ → **2026-12-20 TOC-UP-008 已补齐**（成长观察页展示近 4 周趋势/周对比/30 天月报/本周成长周报/兴趣演变；parent-h5 28 文件 236 测试 + tsc + build 通过，见 `reports/toc-parent-trends-weekly-2026-12-20.md`）。
- CI 两项既有失败已修复（2026-12-20 授权，DOC-135）：`Backend Build & Test` Schema Snapshot Gate 固定 `runs-on: ubuntu-24.04`（runner 默认 26.04 无 `postgresql-client-16`）+ 输出 `pg_dump --version`；`voice-service` torch/torchaudio `2.6.0`→`2.10.0+cpu` 消除 CVE-2026-24747，同步 requirements/Dockerfile/prepare-funasr.sh；本地验证见 `reports/ci-remediation-2026-12-20.md`。
- 硬件终端 doing/101（2026-12-20 已获授权并启动，DOC-134）：服务端已提供稳定联调契约（多孩选择、voice/analyze、续期防重放、签名 nonce 防重放、TTS/SSE、隐私删除、错误码 4xx/401 语义）；固件 HW-001~007/010/011 已完成并 ESP-IDF 5.4.5 首次编译通过（app 1,630,736 B / merged-bin 0x710000 B）；真机 HW-008/009/012 与 E2E 待连接硬件。
- 设备首次上线自动注册的去中心化信任边界（`report/online` 无硬件证明，理论上可被抢先注册；真实硬件联调前建议评估 SN/设备码派生绑定或配对流程增强，涉及协议与固件设计，未擅自改协议）。

---

## 四sexies、家长端成长观察趋势与周报展示（2026-12-20，TOC-UP-008 / DOC-136）

- 端点/服务：`frontend/parent-h5/src/services/endpoints.ts` 新增 `tocAssessmentWeekly`；`services/toc.ts` 扩展 `TocAssessment.trends`（4 周桶/30 天月报/周对比/观察条数）与 `TocAssessmentWeeklyReport`/`TocAssessmentInterestEvolution` 类型，新增 `getTocAssessmentWeekly(profileId)`。
- 页面：`pages/toc-assessment/index.tsx` 并行加载 `/assessment` 与 `/assessment/weekly`；新增「近 4 周变化」（周对比方向、每周等级/陪伴次数/对话轮次/负面占比/风险计数、近 30 天月报、已记录观察条数）与「本周成长周报」（报告周期、highlights、持续兴趣/新发现兴趣）卡片；周报接口失败时仅局部提示，不阻塞基础成长观察展示。
- 验证：`TocAssessmentPage.test.tsx` 新增趋势/周报/降级用例；`apiContract.test.ts` 覆盖新端点；parent-h5 全量 **28 文件 / 236 测试通过** + `tsc --noEmit` 通过 + `npm run build` 通过；无后端/schema 变更，未推送/部署/发布。
- 报告：`reports/toc-parent-trends-weekly-2026-12-20.md`。

---

## 五、引用文件

- 现有引擎：`backend/counseling-ai/src/main/resources/prompts/system/system_student_companion_zh-CN_v1.0.0.md`、`PromptAssemblyService`、`ConversationRiskProcessor`、`ConfidentialityNotice`、`TocDataEraser`、`SmsService`
- 关联设计：`design/doing/100`、`design/doing/101`、`design/his/85`、`design/frozen/89`
- 本专题新增代码：`prompts/system/system_toc_companion_zh-CN_v1.0.0.md`、`TocAssessmentService`、`TocGuardianAlertService`、`TocAssessmentController`、parent-h5 `toc-assessment` 页（TOC-UP-008 补齐趋势/周报展示）
- 2026-12-19 负责人第二条指令：本专题完成后**全面更新本项目所有关联文档**（主设计文档 / TASK-TRACKER / BEACON / DESIGN-OVERVIEW / README / STRUCTURE / DEPLOY-GUIDE 等），届时统一盘点并回写。
