# AI 小学生心理辅导系统 - 任务跟踪表

> ⚠️ **大文档读取纪律（2026-08-13）**：本文件 239KB / 1155 行，**禁止全量 Read**。请按下表行号范围用 `start_line/end_line` 分段读取。行号随编辑漂移，定位前先 `grep -nE '^#{1,3} '` 校准。

## 📑 分段索引（按行号定位）

| 章节 | 行号 | 内容 |
|------|------|------|
| 头部更新登记块 | 1-20 | 历次合并/审计登记（**超长单行，非必要不读**） |
| §一 文档整合 | 49-86 | 当前阶段整合任务 |
| §二 待确认决策 | 87-100 | **待拍板决策（高频查阅）** |
| §三~五 MVP/M2/商业化 | 101-157 | 已完成历史 |
| §六 风险与问题 | 158-170 | 风险跟踪 |
| §七 里程碑 | 171-183 | 里程碑计划 |
| §二十三 设计驱动开发总表 | 595-667 | **按优先级 P0/P1/P2/远期（高频）** |
| §二十四 设计深化追踪 | 740-815 | 逐篇 triage |
| §二十七 过度设计待议 | 857-887 | 议决项 |
| §二十八 深度审计回填 | 888-969 | 回填任务 |
| §二十九~三十五 ticket | 970-1155 | UI测试/告警/Admin/无屏/toC/M3/审计 ticket |

> **常用速查**：待决策→§二(87行)；当前 backlog→§二十三(595行)；挂账 ticket→§二十九起(970行)。

---

> 创建：2026-07-23 | 更新：2026-12-15
> **doing/95 深度审计问题清单合并归档（DOC-121，2026-08-12）**：3 路独立 agent 审计 + P0 交叉复验——OPS-001/002（voice 双 P0）、BACK-001（教师端 classScope 越权面 5 入口治理）、BACK-002（短信警示）、FE-001（DEMO2026 移除）等 P0×5 + P1×6 + P2×13 + P3×8 全闭环（含 code-review H-1/M-1/L-1）；全量回归后端 2190 + 前端 1385（942+214+192+37）+ Python 50 + shell 15/15 全绿；最终态并入 03/04/05/06/09/11/12/15；文件归档 his/95；doing 区清空。
> 创建：2026-07-23 | 更新：2026-08-12
> **板块05 剩余P1+高价值P2清扫批次执行登记（F7，2026-08-12）**：P1-4 随访调度登记挂账（裁决5 落定：checkFollowupDue/getDueFollowups/shouldReferToCase/shouldTerminateRetest/CaseSummary 5 方法保留不动，产品确认上线时再接，本期不接线）/**P1-5 AdminService 导入半成品闭环**（ImportResult 增 initPasswords 第4组件分发随机6位初始密码 + parseCsvLine 引号感知解析 RFC4180 基础（项目无 CSV 库依赖，自写单行解析）+ classCode 必填/超长预校验；AdminController 透传 initPasswords；AdminServiceTest 8 用例 + AdminControllerTest 同步）/ **P2 清扫 10 项**：①板块01 OpsController.requireConfirm 自递归死代码删除（grep 全仓零消费）②板块05 P2-1 maskPhone 三处重复收敛 counseling-common PhoneMasker（前3后4，PiiDesensitizer.maskPhone 私有且后2规则不可复用故新建单源）③P2-2 AliyunSmsService HttpClient 设 requestTimeout 10s（connect+read 双超时）④P2-3 PhoneVerificationService 先发短信成功再写 Redis（发送失败不占冷却键，验证码语义与冷却时长不变）⑤P2-4 TeacherNote 解密 5 处收敛 TeacherNoteStore.decryptContent 读单点（S-006 readDecryptedMessages 模式，加密侧不变）⑥P2-5 DataAnalyticsService 风险频率统计统一 detectedAt 口径（4 处 createdAt→detectedAt）⑦P2-7 OpsInsightsService channelStats 改 DB GROUP BY 下推（tenant_template.notifications）+ DurationBetween 重命名 durationBetween⑧板块04 P2-1 PromptVersionService.invalidateCache 注释改述诚实描述 keys 实现（prompt:* 键规模有限，阻塞风险可接受，低风险方案）⑨板块04 P2-4 RiskMetricsJob.countOverdue SQL 下推 SLA 四档 OR 条件（selectCount，首条 eq+lt 直连避空 or() 非法 SQL）⑩板块06 P2-1 RiskEvent.fromDetection/CounselingSession.create 魔法值改引既有常量/补常量 + P2-2 EmotionDiaryMapper upsertCheckin 租户一致性纵深防线测试（断言 tenant_id 与上下文一致）；**backlog 登记**：其余 P2 项（含 ConversationServiceImpl 依赖 21 重构候选、AdminConsole P1/P3 等）未实施，留后续批次清理；本批次未动 design/doing 报告、未做 git 写操作
> **doing/98 设计与代码全量深度审计登记（2026-08-13）**：3 路独立只读 agent 并行审计（后端/前端/Python+部署+设计一致性）——39 项发现（P0×0 / P1×7 / P2×11 / P3×21），综合评分 6.2、发布就绪 6.5；核心问题域=代码逻辑虚化度（假实现/死表/契约假象/半接线）；实施批次：P1 全闭环（D-01 告警 sum() 修正 / B-01 删 ProfileEffectivenessTracker（PROF-024 回退未实现待 frozen/39 重建）/ B-02 删 VoicePersonaMatcher（TMATCH-002 职责由 VoiceDegradationPolicy 承担）/ B-03 声纹 enroll 语义修复（后端侧闭环：UPLOADED 停留、enroll+taskId 驱动 COMPLETED、DeviceManagement 轮询 5min 超时兑底；真实 enroll 由设备固件携带 taskId 调用——固件侧对接仍登记 frozen/73 跟踪，故审计报告 §八「声纹 enroll ❌ 半接线」表述与后端侧修复状态并存，以后端侧闭环为准） / F-01 student-h5 表外端点入表+消费面双向扫描 / F-16 parent-h5 fillPath 接线+apiPath 助手 / F-02 parent 契约多文件扫描）+ P2 台账修正（D-02 BEACON 17 规则/阈值单值 / D-03 prepare-models.yml 注释 / D-04 design04 §5.5 / D-06 STRUCTURE.md / D-07 ci.yml 注释 / F-05 删 fetchSosTools+设计回改 / F-06 SOS 安全计划静态引导裁决）+ P3 清理（D-05 ser_engines 越界保护 / D-08 tts Dockerfile 对齐 / D-10 dashscope 启动期鉴权探测 / B-07 SecurityConfig headers 合并 / B-08 @Transactional 移除 / B-09 log.warn / F-07/F-08 错误处理收敛+loading 死状态 / F-11~F-17 前端杂项 / F-13 vite-plugin-pwa 死依赖 / F-03/F-04 类型补强）；**B-04 提级登记**：device/report 通道无 HMAC 签名（frozen/73 §九 固件侧未就绪）——生产已上线运行态风险，按「生产已上线运行态缺陷最高优先级」原则**提级 P1 跟踪**（后端单方面加校验会拒绝真实设备上报，需固件配合，不因冻结登记降级）；**B-05 加密待办登记**：FieldEncryptionService 已接线但 ENCRYPTION_ENABLED 默认 false，生产 PII 字段（消息摘要/教师备注/学生画像）明文落库——商业化前必须启用 + 存量回填（frozen/60 COMP-008 关联，未成年心理健康数据 PIPL 合规风险）；剩余 P2×1（B-06 预合成矩阵已随 B-02 收敛）+ P3×若干登记待后续批次；报告落 design/doing/98_设计与代码全量深度审计报告_20260813.md（分块底稿 tmp/audit98/）。
> **doing/98 合并归档（DOC-123，2026-08-13）**：39 项全部闭环（补实施 F-09 admin-web 12 端点显式 VO + F-10 错误模型统一 shared ApiError + D-09 仓库级 .githooks/commit-msg 可选强制；B-05 加密=评估闭环待商业化前启用、B-10 量表=冻结区记录、F-15/F-18=登记型、B-04=裁决提级登记、B-03 固件侧=frozen/73）——最终态并入 04 §9.3（告警语义 D-01/D-10）/ 05 §8.6.1（消费面双向扫描）/ 06 §5.2.1（dashscope 探测）/ 08（声纹 enroll 语义）/ 09 §10.5~10.6（SOS 裁决）/ 10 §2.10·§8.1（PROF-024/TMATCH-002 回退）；文件归档 his/98；doing 区清空；全量回归后端 mvn verify + Python 108/56 + 前端 958/220/219/49 + shell 15 套件全绿（admin-web 49 测试首次全量纳入）。
> **今日变更深度审计登记（DOC-126，2026-08-14）**：improve-codebase-architecture 深度审计 2026-08-14 全部 126 提交（BFS 工具链 + 三项遗留闭环等）——8 候选（Strong×2：99-1 BFS 进程级全量重放模型 / 99-5 DeviceSecurityService 双装配缝；Worth×3：99-2 BFS cli 接口面 / 99-6 设备端点签名样板 / 99-7 加密字段注册表；Speculative×3：99-3 EmotionSelect 预加载删除 vs BEACON #25 红线一致性 / 99-4 useSseStream 超时命名 / 99-8 恒等透传 seam）全部待议决；候选清单落 design/doing/99_今日变更深度审计_20260814.md；Top：99-1 优先（34 分钟 7 连修实证）
> **doing/99 今日变更深度审计合并归档（DOC-127，2026-08-29）**：8 候选全部议决闭环——99-1/99-2 BFS 引擎/CLI 适配解耦（399e04eb：bfs-engine+cli-adapter 分文件 + 150 行单测 + JSON 通道分离 + 超时双检测）+ 99-3 BEACON #25 冲突闭环（27726422 误删裁决，e02c7e7b 恢复情绪页预加载）+ 99-4 SSE 超时 CONNECT/IDLE 语义拆分（5c18bba1，行为零变化）+ 99-5/6/7 装配缝收敛/@DeviceSignature 声明式/EncryptedFieldRegistry 单一事实源（c1e332e9，含 check-commit 构造器纪律钩子，后端 582 用例全绿）+ 99-8 裁决不实施（2026-08-29 项目负责人：99-7 注册表已覆盖加密感知需求，恒等透传保持配置驱动接口契约）；最终态并入 03 §ARCH-005（SSE 超时语义拆分）/ 06 §3.5（加密字段单一事实源 + 99-8 裁决）/ 15 §二（BFS 遍历引擎）/ BEACON #25 附注（误删-恢复溯源）；文件归档 his/99；doing 区清空。
> **生产环境下线状态同步 + 规则导航适配器登记（DOC-128，2026-12-15）**：① 回灌 2026-12-01 生产环境下线台账（design/04 §5.4 / DEPLOY-GUIDE Step 6：2026-11-03/04 主动清理 `/guju/mindsafe`、容器与模型卷，nginx mindsafe 站点停用；`DEPLOY_SSH_KEY` 已从 GitHub Secrets 删除并撤销服务器授权公钥；仍待处理：GitHub Secrets `TEACHER_PASS` 生产口令待删及其他 CD 标识项、服务器残留数据卷/镜像/nginx 配置备份需 root）到 BEACON 当前状态、README 当前状态与文档计数（14 份主文档 / 20 份 frozen）、STRUCTURE 目录与计数、M4 里程碑状态说明（原冻结跟踪不变）；② 新增项目根 `CLAUDE.md`（Claude Code / T3 Code 规则导航适配器：@ 导入 core-identity/core-red-lines + 按需规则映射表，纯导航不复制规则正文；`.qoder/rules/` 与 `AGENTS.md` 同步区未改）；③ `.githooks/commit-msg` 补可执行位并设置 `core.hooksPath=.githooks`；不改任何设计决策、不改变更任务状态。
> **终端对话版本设计草案登记（DOC-129，2026-12-15；同日修订：范围纠正为 toC 家庭版）**：doing/100《终端对话版本 · ESP32-S3 硬件接入方案与 SPEC》生成（硬件 LCKFB-SZPI-ESP32-S3-VA / 立创·实战派 ESP32-S3）——初稿误按 toB 校园终端设计，经项目负责人 2026-12-15 纠正后整体重写为 **toC 家庭版**（波波小伙伴；不做 toB 租户绑定/教师端/设备声纹任务/服务端声纹提取）；基于代码实态盘点 toC 对话缺口 G-1~G-10（G-1 无 toC 对话数据归属模型 / G-2 孩子档案非 users 无身份 / G-3 设备→孩子会话令牌缺失 / G-4 toC 监护人同意缺失 / G-5 设备凭证过期无法自愈 / G-6 隐私删除未覆盖对话数据 / G-7 音色偏好值不在 VALID_PERSONAS / G-8 风险家长推送归 TOC-005 冻结 / G-9 toC 绑定验证码页面丢弃前端不可用 / G-10 声纹按租户 1:N 不适用 toC）；推荐 P0 方案：设备 REST+SSE 复用现有对话/安全引擎 + **虚拟平台租户 TOC + 孩子影子用户（profileId=userId，tenant_id=TOC）**（V50 仅向 public.tenants 插入 TOC 保留租户种子，**待项目负责人审批，红线 #3**）+ 新端点 `POST /api/v1/device/dialogue/session`（设备 token 换孩子 2h accessToken）+ `POST /api/v1/device/report/renew`（HMAC 续期）+ `config/pull` 扩展 children/defaultProfileId + 监护人同意留痕 + `TocDataEraser` 隐私删除扩展 + parent-h5 绑定码/音色修复 + 自研 ESP-IDF 固件（先刷官方 xiaozhi `lichuang-dev` 验证硬件）；待拍板 D-01~D-08 见 doing/100 §九；tickets TD-001~TD-010 登记于 §三十七；**2026-12-15 项目负责人「按推荐执行」已拍板全部 D-01~D-08，Phase 1b 服务端 + parent-h5 + 固件 P0 工程已落地（TD-003~007 ✅ / TD-008 🟡 待编译 / TD-009 部分 / TD-002·010 待实施）**。
> **doing/101 硬件终端后续待办登记（DOC-130，2026-12-19）**：项目负责人指示将硬件终端开发（ESP32-S3，`firmware/esp32-terminal/`）作为后续待办持久化到 `design/doing/101_硬件终端_ESP32-S3_后续实施待办与执行手册.md`（HW-001~013 + 执行手册，见 §三十八）；本次主线为服务端 toC 全流程完善 + 远程服务器部署测试（不在本机部署测试环境）；后续提醒项目负责人启动。
> **doing/102 toC 儿童陪伴聊天助手升级方案登记（DOC-131，2026-12-19）**：`design/doing/102_toC儿童陪伴聊天助手_升级方案与SPEC.md` 生成——toC 从心理陪伴助手升级为儿童陪伴聊天助手（聊天/知识交流/故事儿歌；不显性心理评估；聊天中自然收集 → 成长观察评估 L0~L4 → 分级处置与预警；儿童输出合规）；Phase A 已实施并远程 UAT 验证（`TOC_001` 陪伴提示词、`TocAssessmentService`/评估 API、`TocGuardianAlertService`、parent-h5 成长观察页）；tickets 见 §三十九；toB 零回归。
> **toC 家长端成长观察趋势/周报展示登记（TOC-UP-008，DOC-136，2026-12-20）**：按负责人指令「持续优化提升 To C 端所有开发任务」——parent-h5 `services/endpoints.ts` 新增 `tocAssessmentWeekly`、`services/toc.ts` 扩展 trends/weekly 类型与 `getTocAssessmentWeekly`、`pages/toc-assessment/index.tsx` 并行加载并展示近 4 周趋势/周对比/30 天月报/本周成长周报/兴趣演变（周报失败局部降级）；parent-h5 全量 **28 文件 / 236 测试** + tsc + build 全绿；报告 `reports/toc-parent-trends-weekly-2026-12-20.md`
> **OpenAPI 契约快照刷新与验证登记（TOC-UP-009，DOC-137，2026-12-20）**：按负责人指令，仅用本机已安装/已缓存工具临时启动隔离 PostgreSQL 15 + 本机非生产后端（默认 profile、Flyway 关闭、占位 LLM、仅 127.0.0.1），由实际控制器 `/api-docs` 生成快照：`frontend/student-h5/src/__contract__/openapi.json` 由 121 paths/93 schemas 更新为 **192 paths/139 schemas**（+71/-0，补齐 ToC/设备/家长端点）；`ContractOpenApiIT` 以 `mvn -o` 离线 5/5 验证真实控制器端点覆盖（隔离环境不等同生产依赖联调/上线验证）；student-h5 新增防过期断言先红后绿，全量 78 文件 976 测试 + tsc 全绿；首次 jar 构建未带 `-o`（在离线补充指令前，无法确认完全离线），后续测试使用 `-o`；未连接生产/真实数据、未安装软件/配置凭据、未推送/部署/发布；报告 `reports/openapi-snapshot-refresh-2026-12-20.md`
> **toC 家长端设备偏好面板缺陷修复登记（TOC-UP-010，DOC-138，2026-12-20）**：按负责人指令核对 ToC 任务清单（剩余项均外部受阻，见报告 §五），转审现有核心流程，发现 `frontend/parent-h5/src/pages/toc-devices/index.tsx` 偏好面板从未调用 GET 加载已保存偏好、始终以默认值保存可能覆盖已有设置；仅修复 parent-h5 页面与测试——加载已保存偏好、按后端语义区分无偏好（10003 + `该设备无偏好设置`）与加载失败（失败禁止以默认值保存）、请求序号防迟到 GET/旧保存响应污染新面板、同设备保存串行化/保存期间锁定草稿/重开等待在途 PUT 后 GET；隔离 `mktemp` 副本红测→绿测，定向 43 测试 + parent-h5 全量 28 文件 **247 测试** + tsc + build 全绿；无后端/API/schema 改动；未推送/部署/发布，未安装/配置凭据/接触生产；红测早期环境重定向限制已记录；报告 `reports/toc-preference-panel-fix-2026-12-20.md`
> **toC 隐私控制页删除后跳转与失败处理修复登记（TOC-UP-011，DOC-139，2026-12-20）**：按负责人指令对家长端核心流程做范围有限的非安全缺陷审查——`toc-privacy` 旧页删除成功后仅 `clearTocSession`、未跳转登录页（`design/12` 要求“成功清本地会话跳登录”），删除入口仍显示；仅修复 parent-h5 页面与测试：保持二次确认，删除请求失败不清会话/不跳转/不误报成功；成功后隐藏删除入口、清会话并 `Taro.reLaunch('/pages/toc-login/index')`；导航拒绝不误报删除失败并提供重试；`clearTocSession` 同步抛异常时显示清理失败警告并可重试（H5 `sessionStorageImpl.remove` 静默吞错不可检测的限制已记录，不声称已检测真实存储静默失败）；隔离 `mktemp` 副本完全 mock（未发真实删除）红测→定向 46 + parent-h5 全量 28 文件 **250 测试** + tsc + build 全绿；无后端/API/schema 变更；未推送/部署/发布；报告 `reports/toc-privacy-post-delete-navigation-2026-12-20.md`
> **家长端情绪周报多孩子切换串孩与空态显示修复登记（TOC-UP-012，DOC-140，2026-12-21）**：按负责人「继续下一项家长端核心流程非安全缺陷审查与最小修复」指令，审查 parent-h5 校园家长端情绪周报页：旧页切换孩子时无请求序号/旧数据清理，迟到响应或失败会覆盖当前孩子周报，新请求失败残留上一个孩子周报；无绑定孩子时 loading 恒 true 导致既有空态（BUG-P-P06-01）不显示；仅修复 `pages/report/index.tsx` 与 `ReportPage.test.tsx`——请求序号仅最新请求更新、切换/失败清旧数据、无绑定孩子 loading 初值按子女生效、点击已选孩子不重复请求；隔离 `mktemp` 副本红测 4 failed/11 passed → 定向 15 + parent-h5 全量 28 文件 **254 测试** + tsc + build 全绿；无后端/API/schema 变更；未推送/部署/发布；报告 `reports/toc-report-child-switch-race-2026-12-21.md`
> **家长端同意管理页切换孩子授权状态竞态与二次确认残留修复登记（TOC-UP-013，DOC-141，2026-12-21）**：按负责人「继续下一项家长端核心流程非安全缺陷审查与最小修复」指令，审查 parent-h5 校园家长端同意管理页：旧页切换孩子时授权状态查询无请求序号，迟到旧状态/旧 finally 会覆盖当前孩子状态或提前结束加载；切换孩子未重置二次确认 `confirming`，可能把对小明的确认状态用于小红；仅修复 `pages/consent/index.tsx` 与 `ConsentPage.test.tsx`——状态请求序号保护 then/catch/finally、切换孩子重置确认、点击当前孩子不重复选择；隔离 `mktemp` 副本完全 mock 红测 3 failed/17 passed → 定向 20 + parent-h5 全量 28 文件 **257 测试** + tsc + build 全绿；无后端/API/schema 变更；未推送/部署/发布；报告 `reports/toc-consent-child-switch-state-2026-12-21.md`
> **toC 登录页验证码/登录注册并发提交防护修复登记（TOC-UP-014，DOC-142，2026-12-21）**：按负责人「继续下一项家长端核心流程非安全缺陷审查与最小修复」指令，审查 parent-h5 toC 登录页：旧页发送验证码无在途锁（冷却仅成功后生效），重复点击会并发发送且覆盖倒计时定时器引致多定时器递减/泄漏；登录/注册虽有 loading 视觉状态但无重入保护与禁用，可并发登录或登录在途触发注册；仅修复 `pages/toc-login/index.tsx` 与 `toc.test.tsx`——发送验证码同步在途锁/发送中状态/清理旧定时器、登录注册共享在途锁并禁用按钮；隔离 `mktemp` 副本完全 mock 红测 3 failed/46 passed → 定向 49 + parent-h5 全量 28 文件 **260 测试** + tsc + build 全绿；无后端/API/schema 变更；未推送/部署/发布；报告 `reports/toc-login-concurrent-submit-2026-12-21.md`
> **toC 孩子档案清空可选字段不持久化修复登记（TOC-UP-015，DOC-143，2026-12-26）**：按负责人「整个项目商用准备」指令，隔离副本完成全项目基线核验后修复 `toc-profiles` 编辑清空年龄/性别/兴趣不生效：前端 `handleSave` 对清空可选字段显式提交 `null`（原 `undefined` 被 JSON 丢弃），`services/toc.ts` 新增 `TocProfileUpsertBody`；后端 `TocChildProfileMapper` 新增 `updateProfileFields` 显式 SET（允许 null，WHERE 带 `family_account_id`），`TocFamilyService.updateProfile` 不再使用默认跳过 null 的 `updateById`；隔离 `mktemp` 副本红测后端 counseling-service 2 failures / 前端 1 failed 49 passed → 后端全量 6 模块 **2633 测试**（46+72+530+1370+603+12，2 skipped）+ parent-h5 全量 28 文件 **261 测试** + tsc + `oxlint src` + Taro build 全绿；无 schema/API 路径变更；未推送/部署/发布；报告 `reports/toc-profile-clear-fields-2026-12-26.md`
> **家长端 toC 档案页保存/删除并发与过期编辑态修复登记（TOC-UP-016，DOC-144，2026-12-26）**：按负责人「整个项目商用准备」指令继续审查 `parent-h5/toc-profiles`：旧页保存无在途锁（双击「添加档案」并发 POST 产生重复档案、双击「保存修改」并发 PUT）；删除无在途锁/禁用（双击删除并发 DELETE）；删除正在编辑的档案后 `editingId` 与表单未重置形成过期编辑态；列表加载无请求序号可能被迟到旧列表覆盖；仅修复 `pages/toc-profiles/index.tsx` 与 `toc.test.tsx`——保存/删除在途锁与禁用/删除中态、删除编辑中档案重置表单、`load()` 请求序号；隔离 `mktemp` 副本完全 mock 红测 2 failed/50 passed → 定向 53 + parent-h5 全量 28 文件 **264 测试** + tsc + `oxlint src` + Taro build 全绿；无后端/API/schema 变更；未推送/部署/发布；报告 `reports/toc-profile-concurrency-guards-2026-12-26.md`
> **shell 单测固定 `/tmp` 路径写入治理登记（TEST-ISO-001，DOC-145，2026-12-26）**：按负责人 2026-12-23 验证边界（不在目录外写固定路径，只清理可确认本轮新建资源），修复基线核验中发现的 4 个 shell 单测固定 `/tmp` 写入：`verify-metrics-sync-test.sh`/`verify-config-passthrough-test.sh`/`verify-model-names-test.sh`/`backup-common.sh` 改用 `mktemp`（复用或新建 `$TEST_ROOT`/`$PROBE_OUT`）+ trap 清理，移除 `/tmp/vms-*.log`、`/tmp/vmn-real.log`、`/tmp/vcp-real.log`、`/tmp/bc_probe.out` 固定写入与 `rm -f /tmp/bc_probe.out`；隔离副本原样运行 4/4 通过，固定 `/tmp` 路径运行前后均 ABSENT；无生产代码变更；未推送/部署/发布；报告 `reports/test-shell-isolation-hardening-2026-12-26.md`
> **合规核对：删除权定时清理任务与 AI 生成内容标识登记（COMP-AUDIT-001，DOC-146，2026-12-26）**：按负责人「整个项目商用准备」指令与 design/07 §9 Agent 核对项：① 核对 `DataRetentionCleanupJob`（`@EnableScheduling`、每日 03:00、普通 180 天/高风险 365 天、已完成会话与消息摘要、撤回学生声纹/长期记忆/情绪日记优先清理、三类系统级审计）+ V47 `audit_logs.tenant_id` 可空迁移 + 单测 4 例；更正 Job 过时“无法落库”注释与 `ConsentWithdrawalService` 撤回审计文案（`b5cfcc45`）；隔离副本后端全量 2633 测试通过；真实 DB 调度落库待集成演练，非撤回情绪日记/未完成超期会话留存口径与 ≤15 工作日人工响应待确认；② 核对多端 AI 生成内容标识：student-h5 登录/同意页与家长端成长观察有 AI 身份/非诊断声明，聊天页/固件/教师端无显式 AI 生成标识；文案/位置/元数据方案待负责人/法务决策（红线 #7），未擅自改 UI/固件；报告 `reports/compliance-retention-and-ai-label-audit-2026-12-26.md`
> **全项目商用准备评估、基线与推进计划登记（COMM-READY-001，DOC-147，2026-12-26）**：按负责人「整个项目商用准备，不仅限 To C」指令，隔离 `mktemp` 副本离线实跑全项目基线：后端 6 模块 **2633 tests**（0 failures/2 skipped）、四端 **1525 tests**（admin 64 / parent-h5 264 / student 976 / teacher 221）+ tsc/build/lint(src)、17/17 shell 套件原样通过、voice-service 56 passed/1 skipped、tts-service 99 passed/9 failed（本地 venv 缺 dashscope/edge-tts，未联网安装）、固件宿主 63 checks、e2e 模拟器语法通过；Docker Build Smoke 因本机 Docker daemon 不可用未执行；token/真实 DB 调度/浏览器/真机 E2E 未验证；输出覆盖端到端功能、合规、安全隐私、集成设备、测试验收、运维备份、部署发布、运营准备的分域评估、优先级/依赖/关键路径/验收标准/人日估算（内部约 26-64 人日，外部审批 1-3 月+）与未绕过项；本轮已提交 TOC-UP-015、TOC-UP-016、TEST-ISO-001、COMP-AUDIT-001；不宣称生产就绪；未推送/部署/发布；报告 `reports/commercial-readiness-2026-12-26.md`
> **家长端 toC 设备页解绑并发与列表刷新竞态修复登记（TOC-UP-017，DOC-148，2026-12-26）**：按负责人「整个项目商用准备」指令继续审查 `parent-h5/toc-devices`：旧页解绑无在途锁/禁用（双击并发调用 `tocUnbindDevice`，后失败覆盖成功态）、重试未清旧错误、设备列表 `load()` 无请求序号可能被迟到旧响应覆盖；仅修复 `pages/toc-devices/index.tsx` 与 `toc.test.tsx`——解绑 `unbindingCodesRef` 在途锁 + `unbindingCode`「解绑中...」状态 + 清旧错误、`loadSeqRef` 请求序号；隔离 `mktemp` 副本完全 mock 红测 2 failed/53 passed → 定向 55 + parent-h5 全量 28 文件 **266 测试** + tsc + `oxlint src` + Taro build 全绿；无后端/API/schema 变更；未推送/部署/发布；报告 `reports/toc-device-unbind-concurrency-2026-12-26.md`
> **design/doing 专题核对与 doing/102 合并归档登记（DOING-CLEANUP-001，DOC-149，2026-12-26）**：按负责人 /doing 指令核对 `design/doing/` 3 个专题——① `doing/102` toC 儿童陪伴聊天助手升级（Phase A/B + TOC-UP-007~017）技术范围完成：最终态并入主设计文档 **01/02/03/05/06/07/08/09/10/12/13/15**（含 ToC 表结构/端点/提示词/观察/家长端最终态与测试基线：后端 2633、parent-h5 266、OpenAPI 192/139、UAT PASS=64 历史口径），归档 `design/his/102_toC儿童陪伴聊天助手_升级方案与SPEC.md`，同步 DESIGN-OVERVIEW/STRUCTURE/TASK-TRACKER/BEACON/README/DEPLOY-GUIDE/doc 引用与计数；② `doing/100`/`doing/101` ESP32-S3 硬件接入/后续待办因无板卡（HW-008/009/012/013、E2E-01~13 未执行）及 `report/online` 信任边界/固件显式 mode 规格待审批无法实施，**保留 design/doing 不动**；无源码/API/schema 变更；未推送/部署/发布；报告 `reports/doing-cleanup-2026-12-26.md`
> **toC 商用推进专项修复与推进报告登记（TOC-UP-018/019/020 + TOC-COMM-001，DOC-150~153，2026-12-26）**：按负责人「将 2c 的方向，全面推进商用发布的目标」——① TOC-UP-018/DOC-150 隐私控制页删除在途同步锁/取消确认禁用防重复不可逆删除；② TOC-UP-019/DOC-151 成长观察页切换孩子/卸载请求序号防迟到旧响应覆盖；③ TOC-UP-020/DOC-152 设备绑定提交在途锁/按钮禁用与验证码生成取消保护/旧码重置；隔离 `mktemp` 副本红→绿（红 1 failed/55 passed、1 failed/5 passed、1 failed/10 passed）→ 最终 parent-h5 **28 文件 269 测试** + `tsc --noEmit` + `oxlint src` + Taro build 全绿；四端前端合计 **1530 测试**（admin 64/parent 269/student 976/teacher 221），后端沿用 2633 测试；无后端/API/schema 变更；④ TOC-COMM-001/DOC-153 ToC 商用发布推进报告：TOC-UP-001~020 全部完成，remaining external blockers（真实短信凭据/法务口径/加密启用/硬件真机/信任边界/生产复建与恢复演练/运营准备）逐项登记；未推送/部署/发布；报告 `reports/toc-privacy-delete-concurrency-2026-12-26.md`、`reports/toc-assessment-route-race-2026-12-26.md`、`reports/toc-device-bind-concurrency-2026-12-26.md`、`reports/toc-commercial-release-push-2026-12-26.md`
> **toC 本地商用准备补齐（TOC-UP-021/022，DOC-154/155，2026-12-26）**：继续推进 ToC 剩余本地商用准备项——① TOC-UP-021/DOC-154 后端 `DevicePreferenceService` 更新改用 `DevicePreferenceMapper.updatePreferenceFields` 显式 SET（允许清空 volume/voicePersona/dialoguePref 置 null，WHERE 带 pref_id+family_account_id+device_code），修复 updateById 默认 NOT_NULL 跳过 null 致清空偏好不持久化；隔离 mktemp 副本红测 service 2 failures → 后端全量 **2634 测试**（46+72+530+1371+603+12，0 failures/2 skipped）BUILD SUCCESS；② TOC-UP-022/DOC-155 parent-h5 档案页新增 `validateTocAge` 前端校验（空值允许；非整数/小数/负数「年龄格式不正确」；越界「年龄需在 1-18 之间」，避免 Number("abc")→NaN 序列化 null 静默丢年龄），隔离 mktemp 副本完全 mock 红测 5 failed/64 passed → 定向 69 + parent-h5 全量 **28 文件 274 测试** + tsc + lint(src) + Taro build 全绿；四端前端合计 **1535 测试**（admin 64/parent 274/student 976/teacher 221）；无 schema/API 路径变更；未推送/部署/发布；报告 `reports/toc-preference-clear-fields-2026-12-26.md`、`reports/toc-profile-age-validation-2026-12-26.md`
> **toC 本地商用准备补齐（TOC-UP-023/024，DOC-156/157，2026-12-26）**：① TOC-UP-023/DOC-156 parent-h5 `validateTocNickname` 增加 trim 后 >50 拒绝、新增 `validateTocInterests`（空允许，trim 后 >500 拒绝，文案对齐后端），档案保存前校验且不发起请求；② TOC-UP-024/DOC-157 设备页解绑当前展开偏好面板的设备成功后关闭面板、清空 `prefMsg`、复位加载/保存状态并递增偏好请求序号失效迟到 GET/保存回调；隔离 mktemp 副本完全 mock 红测 6 failed/69 passed → 定向 75 + parent-h5 全量 **28 文件 280 测试** + tsc + lint(src) + Taro build 全绿；四端前端合计 **1541 测试**（admin 64/parent 280/student 976/teacher 221）；后端沿用 2634 测试；无后端/API/schema 变更；未推送/部署/发布；报告 `reports/toc-profile-field-limits-2026-12-26.md`、`reports/toc-unbind-pref-panel-reset-2026-12-26.md`
> **toC 本地商用准备补齐（TOC-UP-025~031，DOC-160~166，2026-12-26）**：继续推进 ToC 剩余本地商用准备项——① TOC-UP-025/DOC-160 `DevicePreferenceService` 并发首次 insert 撞 `uk_device_prefs_family` 回查并发行并转 `updatePreferenceFields` 更新；② TOC-UP-026/DOC-161 `TocFamilyService.parseAge` 拒绝小数截断与整数溢出回绕；③ TOC-UP-027/DOC-162 `DeviceMapper.resetFactoryState` 显式 SET `server_url=NULL`；④ TOC-UP-028/DOC-163 `TocAuthService.sendCode` 改用 Redis `setIfAbsent` 原子冷却键、失败/异常释放并记录日志；⑤ TOC-UP-029/DOC-164 `toc-assessment` 缺少 profileId 分支递增请求序号使在途旧请求失效；⑥ TOC-UP-030/DOC-165 `toc-privacy` 删除成功后置 `deletedRef` 并递增序号忽略迟到/卸载清单响应；⑦ TOC-UP-031/DOC-166 `DeviceService.unbind/factoryReset` 与 `TocDeviceService.unbind` 补齐 `@Transactional`；隔离 mktemp 副本红→绿（后端定向 71 passed、全量 6 模块 **2639 tests 0 failures/0 errors/0 skipped** BUILD SUCCESS；parent-h5 **28 文件 282 tests** + tsc + lint(src) + Taro build + 覆盖率四维度 ≥80% 全绿；四端 1543 测试）；无 schema/API 路径变更；未推送/部署/发布；报告 `reports/toc-preference-upsert-race-2026-12-26.md`、`reports/toc-profile-age-exact-integer-2026-12-26.md`、`reports/toc-device-factory-reset-2026-12-26.md`、`reports/toc-auth-send-code-cooldown-2026-12-26.md`、`reports/toc-assessment-missing-profile-race-2026-12-26.md`、`reports/toc-privacy-overview-late-response-2026-12-26.md`、`reports/toc-device-write-transactionality-2026-12-26.md`
> **toC 本地商用准备补齐（TOC-UP-032~037，DOC-167~172，2026-12-27）**：继续推进 ToC 剩余本地商用准备项——① TOC-UP-032/DOC-167 `DeviceService.unbind`/`TocDeviceService.unbind` 增加 `@Transactional(noRollbackFor = BizException.class)`，避免隐私删除 catch 跳过失败设备时外层事务被标记 rollback-only（UnexpectedRollbackException）；② TOC-UP-033/DOC-168 `TocAuthService.verifyCode` 验证码校验成功后 Redis Lua compare-and-delete 原子消费，防并发重放/误删新码；③ TOC-UP-034/DOC-169 `TocFamilyService.updateProfile` 更新影响 0 行抛 `RESOURCE_NOT_FOUND` 并跳过影子身份重建；④ TOC-UP-035/DOC-170 parent-h5 `toc-profiles` 删除在途切换编辑另一档案不误清空新编辑态（`editingIdRef`）；⑤ TOC-UP-036/DOC-171 parent-h5 `toc-devices` 解绑在途切换其他设备偏好不误关闭新面板（`prefOpenRef`）；⑥ TOC-UP-037/DOC-172 parent-h5 `device` 配置页绑定验证码生成失败可重试；隔离 mktemp 副本红→绿（后端定向 65 passed、全量 6 模块 **2643 tests 0 failures/0 errors/0 skipped** BUILD SUCCESS；parent-h5 **28 文件 285 tests** + tsc + lint(src) + Taro build + 覆盖率四维度 ≥80% 全绿；四端 **1546 测试**）；无 schema/API 路径变更；未推送/部署/发布；报告 `reports/toc-privacy-unbind-rollback-only-2026-12-27.md` 等 6 份
> **toC 本地 PostgreSQL 集成复核（TOC-INT-001，DOC-173，2026-12-27）**：新增 `backend/counseling-app/src/test/java/com/mindsafe/TocPostgresIntegrationIT.java`（`*IT`，CI failsafe 包含、surefire 单测不包含），在隔离本机 PostgreSQL 15.17 + Spring Boot 真实事务代理下验证：TOC-UP-027 恢复出厂清空 server_url/解绑、TOC-UP-034/015 档案清空与更新 0 行、TOC-UP-032 unbind 业务异常不回滚外层事务、TOC-UP-007 隐私全量删除跨表提交、TOC-UP-021 偏好显式置 null；5/5 通过；对照回退 noRollbackFor 复现 `UnexpectedRollbackException`；隔离 PG 按序执行 48/50 迁移（跳过需 pgvector 的 V24/V30）；后端单测仍 **2643 tests 0 failures/0 errors/0 skipped**；限制：本机无 Redis（TOC-UP-033 Lua 仅 Mockito）、无 pgvector/完整 Flyway、未推送触发 CI；隔离 PG 已停止、副本已删除确认 ABSENT；报告 `reports/toc-postgres-integration-2026-12-27.md`
> **正式发布技术实施与合规交付（TOC-UP-038/039，OPS-REL-001，COMP-DELIV-001；DOC-174~177，2026-12-27）**：按负责人指令实施——① TOC-UP-038/DOC-174 `report/online` 信任边界（SN≤32、deviceCode=DeviceCodeUtil.generate(sn)、已登记 SN 一致；模拟器负向断言；隔离副本红→绿，后端全量 **2646 tests**）；② TOC-UP-039/DOC-175 AI 生成内容显式标识（student-h5 聊天 header/AI 气泡、parent-h5 成长观察、teacher-web 摘要/档案；student 978/parent 285/teacher 221 测试；四端构建并生产部署）；③ OPS-REL-001/DOC-176 生产发布（备份+回滚素材、最新后端/四端前端部署、nginx 全量路由与 `/parent/` 等安全头、`ENCRYPTION_ENABLED=true` 密钥有效/回填 45 行后换新库 50 迁移无 UAT 残留、SSH 低风险加固、UAT 模拟器 PASS=64）；云安全组/WAF 无云凭据未做、异地备份按负责人决定不做记为风险；④ COMP-DELIV-001/DOC-177：`compliance/` 隐私政策/用户协议/儿童规则/法务复核清单草案 + 算法/教育 App/ICP/等保/企业主体清单（AI 不承担律师/法务角色，待负责人/律师/机构审定提交）；报告 `reports/toc-trust-boundary-report-online-2026-12-27.md`、`reports/ai-generated-content-labels-2026-12-27.md`、`reports/production-release-ops-2026-12-27.md`、`reports/compliance-deliverables-2026-12-27.md`
> **异机加密备份与定期恢复演练登记（OPS-BACKUP-001，DOC-178，2026-12-27）**：按负责人「按建议执行」实施——`scripts/offsite-backup.sh`（SSH 拉取最新已验证 DB dump + `ENCRYPTION_*`，GPG AES-256 流式加密，Keychain 口令，SHA-256 校验，14 份保留）、`scripts/offsite-restore-drill.sh`（远端 `--network none` pgvector/pg16 隔离恢复，校验 Flyway=50/计数）、`deploy/launchd/*.plist`；本机 LaunchAgents 已加载（每日 03:20 备份、每月 1 日 04:30 演练）并实测 exit 0；首次备份 `daily/mindsafe_20261227_101750.dump.gpg` 31,746 bytes + `keys/encryption-env-*.env.gpg`；恢复演练 PASS（tenants=3/users=4/其他 0，与 manifest 一致）；报告 `reports/offsite-encrypted-backup-2026-12-27.md`；待负责人将 Keychain 口令另存至独立密码管理器/保险柜并复制密文到离线介质。
> **ToC 本地准备补齐登记（TOC-UP-040/041，DOC-179/180，2026-12-27）**：按负责人「继续推进 ToC 剩余可本地完成的商用准备项」——① TOC-UP-040/DOC-179 `TocObservationService` 观察合并改用 `StudentProfileMapper.updateTocObservationFields` 乐观版本更新（CAST jsonb + WHERE version=expectedVersion），冲突时重读重试最多 3 次（耗尽放弃并 WARN，不覆盖他人结果），防并发会话结束回写画像丢失观察；补 `TocPostgresIntegrationIT` 真实 PG 用例；② TOC-UP-041/DOC-180 `TocDeviceService.setPreferences` 写入前后家庭归属校验，写入期间并发解绑则清理偏好并拒绝，`TocPreferenceController.set` 统一委托；隔离 mktemp 副本红→绿（TOC-UP-040 红 5 failures→7 passed；TOC-UP-041 红→绿 9+5 passed），后端全量 **2650 tests 0 failures/0 errors/0 skipped**、真实 PG 集成 **6/6**；无 schema/API 路径变更；本地提交 `7d1a63e4`/`bea8df7a` 未推送/未部署/未发布；报告 `reports/toc-observation-optimistic-merge-2026-12-27.md`、`reports/toc-preference-save-unbind-race-2026-12-27.md`
> **ToC 真实 Redis 集成复核登记（TOC-INT-002，DOC-181，2026-12-27）**：新增 `TocRedisIntegrationIT`（`*IT`，CI failsafe 随 CI Redis 服务运行；surefire 不计入），在本地隔离 PG15 + 远程临时隔离 `redis:7-alpine` 容器（仅 127.0.0.1 随机端口 + SSH 隧道，无生产数据）实跑 3/3 通过：TOC-UP-028 失败释放冷却键/重试成功/冷却 TTL/并发发送仅一次短信；TOC-UP-033 同一验证码并发登录恰好 1 成功 1 BizException 且 code/attempts 键删除（Lua compare-and-delete 生效）；临时容器/隧道/本地 PG/副本均已清理（ABSENT）；无生产代码/API/schema 变更；本地提交未推送/未部署；报告 `reports/toc-redis-integration-2026-12-27.md`
> **ToC 本地准备补齐登记（TOC-UP-042/043，DOC-182/183，2026-12-27）**：① TOC-UP-042/DOC-182 parent-h5 `toc-profiles` 保存完成仅当仍为本次提交编辑/新建态才重置表单（防保存期间切换编辑被清空），保存当前编辑档案在途时忽略其删除点击；② TOC-UP-043/DOC-183 `TocAuthService.rateLimitCheck` 改用 Lua 原子 INCR+首次 EXPIRE，防 `increment`/`expire` 非原子导致计数键无 TTL 永久锁号；`TocRedisIntegrationIT` 增加真实 Redis 限流 TTL 用例；隔离 mktemp 副本红→绿（前端红 2 failed/62 passed→64 passed；后端红 1 failure→19 passed），parent-h5 全量 **28 文件 287 测试** + tsc/lint/build/coverage 四维 ≥80%（92.46/85.69/87.55/94.90）、后端全量 **2651 tests 0 failures/0 errors/0 skipped**、真实 Redis 集成 **4/4**、PG 集成 **6/6**；四端 1550 测试；无 schema/API 变更；本地提交未推送/未部署；报告 `reports/toc-profile-save-edit-race-2026-12-27.md`、`reports/toc-auth-rate-limit-atomic-2026-12-27.md`
> **ToC 本地准备补齐登记（TOC-UP-044/045，DOC-184/185，2026-12-27）**：① TOC-UP-044/DOC-184 修复 COMP-008 加密启用后 `FieldEncryptionService` 随机 IV 导致 `TocAuthService` 手机号等值检索失效（登录恒「账号不存在」、重复注册预检失效并可绕过 `uk_toc_family_phone` 唯一约束）的 P0 缺陷——新增确定性加密 `encryptDeterministic`（`v{n}d:` 格式，IV=HMAC-SHA256(key, 域分隔‖明文) 前 12 字节；同明文同密钥恒同密文），仅 `toc_family_accounts.phone` 标记 deterministic；`TocAuthService.register/login` 改用确定性密文；`EncryptionBackfillService` 启动把明文/历史随机 IV 密文/旧版本确定性密文归一化为当前版本确定性密文（幂等；不可解密保持原样并 WARN）；`decrypt` 兼容 `v{n}:` 与 `v{n}d:`，`reEncrypt` 保留确定性；无 schema/API 变更；② TOC-UP-045/DOC-185 parent-h5 `toc-login` 发送验证码在途修改手机号/卸载后迟到响应不回显验证码、不启动倒计时、不覆盖错误；手机号变更清空旧回显与倒计时；隔离 mktemp 副本红→绿（后端红 2 failures/21→定向 50 + 全量 **2661 tests** 0 failures/0 errors/0 skipped，真实 PG 集成 **7/7**（新增确定性手机号查询/唯一约束用例），真实 Redis 集成 **4/4**；前端红 3 failed/64 passed→定向 78 + parent-h5 全量 **28 文件 290 测试** + tsc/lint/build/coverage 四维 ≥80%（92.55/85.65/87.71/95.04））；四端 1553 测试；临时 Redis 容器/隧道/PG/副本均已清理（ABSENT）；本地提交未推送/未部署；**部署前生产（ENCRYPTION_ENABLED=true）toC 登录受该缺陷影响**；报告 `reports/toc-phone-encryption-searchable-2026-12-27.md`、`reports/toc-login-stale-code-response-2026-12-27.md`
> **推送与生产部署登记（OPS-REL-002，DOC-186，2026-12-27）**：按负责人「批准推送并部署修复到生产」——① 本地 11 个提交推送 `origin/main`（`f9d630c7..9a6eee5d`），CI run `52093967270` success（Backend Build & Test 含 `TocPostgresIntegrationIT` 7/7 + `TocRedisIntegrationIT` 4/4，failsafe IT 41 全过，覆盖率 91%/90%）；② 生产回滚保护（镜像 tag `mindsafe/backend:local-pre-tocenc-20261227`、parent-h5 旧 dist tar、DB dump `mindsafe_20261227_182328.dump` 校验通过）后 tar-over-ssh 同步 backend 源码并远程 compose build/up，新镜像 `sha256:386b0e22` 容器 healthy，启动日志「字段加密服务初始化: 已启用, activeKeyVersion=1」「存量明文加密回填完成 total=0」；③ parent-h5 隔离副本构建（`COPYFILE_DISABLE=1` 上传，24 文件 md5 一致，旧 dist 保留 `dist.bak-20261227-tocenc`）；外部 `/parent/`、`/parent/toc/login` 200 且含全量安全头，`/api/actuator/health` 401，chunk md5 一致；④ 生产 toC 定向验证（合成手机号 `138****9126`）：注册成功→登录成功返回 token（P0 修复点）→重复注册 HTTP 400 `code=10002`「该手机号已注册，请直接登录」→库内 `phone` 前缀 `v1d:`、长度 56、ACTIVE；清理合成账号 `DELETE 1`（计数回到 0）；后端无新增 ERROR；⑤ 本地隔离构建目录 `/private/tmp/mindsafe-deploy-*` 已删除确认 ABSENT；未改 `.env`/密钥/schema；未运行全量 smoke（避免向换新库写入合成数据）；报告 `reports/production-deploy-toc-fixes-2026-12-27.md`
> **数据保留期清理与同意撤回真实 PG 集成验证登记（COMP-INT-001，DOC-187，2026-12-27）**：按负责人「继续推进商用准备可本地完成项」，补齐 `reports/compliance-retention-and-ai-label-audit-2026-12-26.md` §1.2-1 验证缺口——新增 `backend/counseling-app/src/test/java/com/mindsafe/DataRetentionCleanupIT.java`（`*IT`，CI `mvn verify`/failsafe 执行）2 例：① 180/365 保留期规则（到期普通/高风险摘要与会话删除、未到期/高风险 200 天/非 completed 保留）+ 系统级 `DATA_RETENTION_CLEANUP` 审计（tenant_id NULL）经 @Async+TaskDecorator 真实落库、无 ERROR 审计；② 同意撤回（冻结账号+删画像+consent_withdrawal 留痕+删旧 guardian_consent+幂等，`CONSENT_WITHDRAW` 审计带租户）与撤回学生声纹/长期记忆/情绪日记优先清理（未撤回学生数据保留，`DATA_RETENTION_WITHDRAWAL_CLEANUP` 系统审计 tenant_id NULL）；隔离 PG15.17（随机端口 65104，48/50 迁移跳过需 pgvector 的 V24/V30，`CI_DB_URL` 外置模式 + `SPRING_FLYWAY_ENABLED=false`）+ `mvn -o` 离线实跑 **2/2 passed**；负向对照（`MINDSAFE_SECURITY_DATA_RETENTION_*_SESSION_DAYS=99999`）复现失败 `expected 0 but was 1`；与 `TocPostgresIntegrationIT` 同库同批 **9/9**；后端全量单测 **2661 tests 0 failures/0 errors/0 skipped**；无生产代码/schema/API 变更；未改留存口径（待确认项不变）；隔离目录已清理 ABSENT；已推送 `567b9b53`，CI run 52099913240 success（PG16.16 全 50 迁移下 DataRetentionCleanupIT 2/2、failsafe IT 43/43）；报告 `reports/data-retention-cleanup-pg-it-2026-12-27.md`
> **parent-h5 校园家长端提交防重登记（TOC-UP-046/047，DOC-188，2026-12-27）**：按负责人「继续推进商用准备可本地完成项」继续本地代码审查修复——① TOC-UP-046 `frontend/parent-h5/src/pages/consent/index.tsx` 撤回 `handleWithdraw` 增加 `withdrawingRef` 同步在途锁（`loading` 状态更新异步，快速双击会并发两次 `withdrawConsent`）；撤回在途时 `handleSelectChild` 忽略切换孩子、孩子按钮 `disabled={loading}`；「取消」按钮 `disabled={loading}` 且处理器判 ref 防撤回中关闭确认区；② TOC-UP-047 `frontend/parent-h5/src/pages/verify/index.tsx` `handleSubmit` 增加 `submittingRef` 同步在途锁（提交按钮同时挂 `onClick` 与 `formType=submit` 且 `<Form onSubmit>` 同一处理器，快速双击可并发两次 `parentLogin/parentRegister`）；隔离副本红测 **2 failed | 35 passed (37)**（均 `expected 1 times, but got 2 times`）→ 绿 定向 **37 passed**、parent-h5 全量 **28 文件 293 测试** + `tsc --noEmit` + `oxlint src`（2 条既有 warning）+ `taro build --type h5` + 覆盖率 **92.75/85.81/88.15/95.20**（四维度 ≥80%）全绿；四端 **1556** 测试（admin 64 / parent-h5 293 / student 978 / teacher 221，其他三端沿用历史计数）；无后端/API/schema 变更；隔离目录已清理 ABSENT；本地提交未推送；报告 `reports/parent-h5-consent-verify-submit-race-2026-12-27.md`
> **校园家长端注册账号接管漏洞修复登记（TOC-048，DOC-189，2026-12-27）**：按负责人「请继续推进商用准备中可在本地完成的事项」继续本地代码审查修复——① 高危：`ParentAuthService.doRegister` 对已注册手机号（同租户）追加绑定新孩子时未校验原密码，只判断未绑定当前学生即 `createLink` 并返回既有账号，控制器随后签发该账号 token（仅凭同租户任一家庭码 + 已注册家长手机号 + 任意 ≥6 位密码即可接管既有家长账号、读取/撤回其全部孩子数据）；修复：追加绑定前 `passwordEncoder.matches(password, existing.getPasswordHash())`，不匹配抛 `BizException(PARAM_INVALID,"该手机号已注册，请输入原密码；如忘记密码请联系学校重置")` 且不写关联不签发 token；② `parent_accounts.uq_parent_phone` / `parent_student_links.uq_parent_student` 并发冲突原抛 `DuplicateKeyException` 落 500 → 捕获转 `BizException`「该手机号已注册，请直接登录或稍后重试」/「该手机号已绑定此学生，请直接登录」；验证：`ParentAuthServiceTest` 红 **3 failures/13**（未抛异常即错误密码注册成功；两并发用例抛 DuplicateKeyException）→ 绿 **13/13**；后端全量 **2664 tests 0 failures/0 errors/0 skipped**（service 1401）；新增 `ParentAuthFlowIT`（HTTP + 真实 PG：首次注册 200→错密码 400/10002 且关联不变/原密码追加第二孩同一 parentId 2 孩子/重复绑定 400）**1/1**，负向对照（仅隔离副本移除原密码校验）复现 `expected 400 but was 200` 失败；与 `TocPostgresIntegrationIT` 7 + `DataRetentionCleanupIT` 2 同库同批 **10/10**；隔离 PG15 48/50 迁移（跳过 V24/V30，V16 家长表在内）；无 schema/API 变更；隔离目录已清理 ABSENT；本地提交未推送；报告 `reports/parent-register-password-takeover-2026-12-27.md`
> **推送与生产部署登记（OPS-REL-003，DOC-190，2026-12-27）**：按负责人「批准推送提交 `90546567`、`0dc54223` 并部署到生产」——① 推送 `7c774969..0dc54223`，CI run `52102904477` success（`ParentAuthFlowIT` 1/1、`DataRetentionCleanupIT` 2/2、`TocPostgresIntegrationIT` 7/7、`TocRedisIntegrationIT` 4/4，failsafe IT 44 全过，覆盖率 91%/90%）；② 生产回滚保护（backend 镜像 tag `local-pre-parentauth-20261227`、parent-h5 旧 dist tar、DB dump `mindsafe_20261227_194324.dump` 校验通过）后 tar-over-ssh 同步 backend 源码并远程 compose build/up，新镜像 `sha256:6850101e` 容器 healthy，启动日志加密启用 activeKeyVersion=1、回填 total=0；③ parent-h5 隔离副本构建（HEAD 源码 md5 一致；24 文件 md5 一致，仅 chunk/205.js、chunk/68.js 变化；旧 dist 保留 `dist.bak-20261227-parentauth`）；外部 `/parent/`、`/parent/toc/login` 200 且含全量安全头，`/api/actuator/health` 401，chunk md5 一致；④ 生产定向验证（合成数据）：首次注册 200 `code=0` → 同手机号+另一家庭码+错误密码 **400 `code=10002`「该手机号已注册，请输入原密码；如忘记密码请联系学校重置」且无 data** → 原密码追加绑定 200 同一 parentId 2 孩子 → 库内 1 账号 2 关联 → 精确清理恢复基线 `0|0|4`，无新增 audit 行、无新增 ERROR；⑤ 隔离构建目录已清理 ABSENT；未改 `.env`/密钥/schema；未运行全量 smoke；报告 `reports/production-deploy-parent-auth-2026-12-27.md`
> **toB 手机验证码服务并发原子性加固登记（TOC-049，DOC-191，2026-12-27）**：按负责人「继续推进商用准备中可在本地完成的事项」继续本地代码审查修复——① `PhoneVerificationService.sendCode` 原 `hasKey(cooldownKey)` 检查 + 发送成功后才 `set(cooldownKey)` 非原子（并发请求可同时通过检查重复发短信、验证码互相覆盖）→ 改为发送前 `redisTemplate.opsForValue().setIfAbsent(cooldownKey, "1", 60, SECONDS)` 原子抢占，短信失败/异常/写码异常时 `releaseCooldown` 删除冷却键（保留 P2-3 失败不占冷却语义）；② `verifyCode` 原 `get`+比较+`delete` 非原子（并发可重放、无条件 DEL 可能误删新码）→ 新增 `CONSUME_CODE_SCRIPT` Lua compare-and-delete 原子消费，返回 1 才成功并删 attempt 键；验证：`PhoneVerificationServiceTest` 红 **3 failures + 2 errors/9**（未调用 setIfAbsent/未释放冷却/Lua 未调用且已消费场景返回 true）→ 绿 **9/9**（更新既有 3 例契约 + 新增 5 例）；后端全量 **2669 tests 0 failures/0 errors/0 skipped**（service 1406）；新增 `PhoneVerificationRedisIT`（真实 Redis 7 + 隔离 PG15：并发发送仅 1 次短信、失败释放冷却后可重试且 60s 冷却生效、并发校验仅 1 次成功且键清除）**3/3**，与 `GuardianConsentFlowIT`（真实 Redis+HTTP）同批 **9/9**；隔离 PG15 48/50 迁移（跳过 V24/V30）；远程临时隔离 `redis:7-alpine` 容器（`mindsafe-it-redis-sms-0bec67`，127.0.0.1 随机端口 32769，无持久卷）+ SSH 隧道用后全部清理（容器残留 0、隧道端口关闭、PG 停止、副本 ABSENT）；无 schema/API 变更；本地提交未推送；报告 `reports/phone-verification-redis-atomic-2026-12-27.md`
> **推送与生产部署登记（OPS-REL-004，DOC-192，2026-12-27）**：按负责人「批准推送 `940d9acd`、`7f723a5b` 并部署到生产」——① 推送 `1acffcdf..7f723a5b`，CI run `52105393512` success（`PhoneVerificationRedisIT` 3/3、`ParentAuthFlowIT` 1/1、`DataRetentionCleanupIT` 2/2、`TocPostgresIntegrationIT` 7/7、`TocRedisIntegrationIT` 4/4，failsafe IT 47 全过，覆盖率 91%/90%）；② 生产回滚保护（backend 镜像 tag `local-pre-smsatomic-20261227`、DB dump `mindsafe_20261227_200453.dump` 校验通过）后 tar-over-ssh 同步 backend 源码并远程 compose build/up，新镜像 `sha256:1ea759d0` 容器 healthy，加密启用 activeKeyVersion=1、回填 total=0；③ 生产定向验证：合成试用儿童 `DEMO2026` age=9 注册 200 → 并发两个线程 `POST /api/v1/auth/guardian-consent/request` 同合成手机号 → 状态 `[200,400]`（400 `code=10002`「发送过于频繁，请 60 秒后重试」）证明 setIfAbsent 原子冷却生效；④ 清理：`DELETE consent_records` 1 / `DELETE users` 1 / `DEMO2026 used_count` 1→0，基线恢复 `users=4 / consent_records=0 / audit_logs=1 / used_count=0`；Redis 临时键随 TTL 自动过期；无新增 ERROR，容器 healthy；⑤ 仅部署后端，未改 `.env`/schema；未运行全量 smoke；报告 `reports/production-deploy-sms-atomic-2026-12-27.md`
> **后端 Redis 原子性收口与验证码校验原子化登记（TOC-050，DOC-193，2026-12-28）**：按负责人「继续推进商用准备中可在本地完成的事项」继续本地代码审查修复——① `PhoneVerificationService`/`TocAuthService` 验证码校验改单 Lua 脚本原子执行（检查失败次数+比对+成功 compare-and-delete 消费；失败计数 INCR+首次 EXPIRE；第 5 次失败立即废码），修复 toB attempts `get`→`set` 并发丢失更新（真实 Redis 负向对照：旧实现 5 次顺序失败/8 线程并发错误后正确码仍通过 2/2 红）与 toC 读取/消费分离，`sendCode` 验证码写入+清旧失败计数改 SET EX+DEL 原子；② `RateLimiter` 两重载、`UsageTimeLimitService.addUsage`、`LoginLockoutService.recordFailure` 改 Lua 原子 INCR/INCRBY+首次 EXPIRE/PEXPIRE（防无 TTL 永久限流/永久超限/永久锁定）；③ `RedisChatMemoryRepository` saveAll/append 改原子 DEL+RPUSH+PEXPIRE（防记忆无 TTL 永久留存）；红 6 类 24 failures+4 errors/75→定向 75/75、后端全量 2675 tests 0 failures/0 errors/0 skipped；新增 `RedisAtomicityIT` 真实 Redis 7 7/7，同批 `PhoneVerificationRedisIT` 3/3、`TocRedisIntegrationIT` 4/4、`GuardianConsentFlowIT` 6/6 合计 20/20；无 schema/API/配置变更；隔离资源已清理；本地提交未推送；报告 `reports/redis-atomicity-hardening-2026-12-28.md`
> **推送与生产部署登记（OPS-REL-005，DOC-194，2026-12-28）**：按负责人「批准推送并部署到生产」——① 推送 `a5caaea9..40d2793c`（df617526/40d2793c），CI run `52237334322` success（RedisAtomicityIT 7/7、PhoneVerificationRedisIT 3/3、TocRedisIntegrationIT 4/4、GuardianConsentFlowIT 6/6，failsafe IT 54 全过，覆盖率 91%/90%）；② 生产回滚保护（backend 镜像 tag `local-pre-redisatomic-20261228`、DB dump `mindsafe_20261228_141505.dump` 校验通过）后 rsync 同步 backend 源码并远程 compose build/up，新镜像 `sha256:dde88875` 容器 healthy，加密启用 activeKeyVersion=1、回填 total=0；③ 生产定向验证（合成数据）：ToC 错误码 #1-#4 400、#5「次数过多，请重新获取」即时废码→正确码 400；另一手机正确码注册 200 + 同一码重放 400；toB 合成试用儿童 DEMO2026 age=9 注册 200 → 并发两次 `guardian-consent/request` `[200,400]`（原子冷却）→ 8 线程并发 `guardian-consent/confirm` 错误码全部 401、日志「验证码暴力尝试锁定 ... attempts=5」→ 正确码 401；④ 清理：DELETE consent_records 1 / DELETE users 1 / DELETE toc_family_accounts 1 / `DEMO2026 used_count` 1→0，基线恢复 `users=4 / consent_records=0 / audit_logs=2 / toc_family_accounts=0 / DEMO2026 used_count=0`；Redis 临时键随 TTL 自动过期；无新增 ERROR，容器 healthy；⑤ 仅部署后端，未改 `.env`/schema；未运行全量 smoke；报告 `reports/production-deploy-redis-atomic-2026-12-28.md`
> **Refresh Token 轮换并发重放修复登记（TOC-051，DOC-195，2026-12-28）**：按负责人「继续推进商用准备中可在本地完成的事项」——① `AuthController.refresh` 原 `isBlacklisted` 检查 → 签发新双 token → `blacklist` 拉黑两步非原子，并发使用同一 refresh token 可同时通过检查并各自换发新令牌；② `TokenBlacklistService.consumeIfActive` 以 Redis `SET NX PX`（TTL=剩余有效期）原子消费旧 jti，返回 false（已消费/已拉黑/过期）即 401「令牌已失效，请重新登录」不签发，ToC 禁用账号守卫顺序保持；③ 红 `AuthControllerTest#refresh_concurrentReplayOnlyOneIssued`（expected 1 but was 2）→ 定向 `TokenBlacklistServiceTest` 8/8 + `AuthControllerTest` 34/34、后端全量 **2680 tests** 0 failures/0 errors/0 skipped；真实 Redis 7 + 隔离 PG15 IT `RedisAtomicityIT` **8/8**（新增 8 线程并发 consumeIfActive 仅 1 成功）+ 同批 21/21；无 schema/API/配置变更；隔离资源已清理；本地提交未推送；报告 `reports/refresh-token-rotation-race-2026-12-28.md`
> **推送与生产部署登记（OPS-REL-006，DOC-196，2026-12-29）**：按负责人「批准推送 f77b52f8、ee2bb2f9 并部署到生产」——① 推送 `b600c3e1..ee2bb2f9`（f77b52f8/ee2bb2f9），CI run `52419821613` success（RedisAtomicityIT 8/8、PhoneVerificationRedisIT 3/3、TocRedisIntegrationIT 4/4、GuardianConsentFlowIT 6/6，failsafe IT 55 全过，覆盖率 91%/90%）；② 生产回滚保护（backend 镜像 tag `local-pre-refreshatomic-20261229`、DB dump `mindsafe_20261229_085043.dump` 校验通过）后 rsync 同步 backend 源码并远程 compose build/up，新镜像 `sha256:a1cb95aa` 容器 healthy，加密启用 activeKeyVersion=1、回填 total=0；③ 生产定向验证（合成数据）：合成手机 `137****9947` send-code 200 → register 200（familyAccountId 98553472-…）→ 8 线程并发 refresh 同一 refresh token 恰好 1 成功（200 code=0）+ 7 拒绝（401 code=20001「令牌已失效，请重新登录」）→ 旧 token 重放 401 → 新 refresh token 使用一次 200 → 再重放 401；④ 清理：DELETE toc_family_accounts 1 行，基线恢复 `toc_family_accounts=0/toc_child_profiles=0/users=4/consent_records=0/audit_logs=2/DEMO2026 used_count=0`；已消费 jti 黑名单键随 TTL 过期；最近 10 分钟 ERROR 仅既有 SMS-DEV-ONLY 启动警示，5 容器 healthy；⑤ 仅部署后端，未改 .env/schema；未运行全量 smoke；报告 `reports/production-deploy-refresh-atomic-2026-12-29.md`
> **试用邀请码并发消费原子性修复登记（TOC-052，DOC-197，2026-12-29）**：按负责人「继续推进商用准备中可在本地完成的事项」——① `TrialAuthService.doRegisterTrialUser` 原 `selectOne` 校验 → 创建用户/同意 → `updateById(usedCount=读值+1)` 两步非原子，并发注册同一邀请码可同时通过校验（单次码被多人使用、共享码超上限且计数丢失更新）；② 新增 `TrialInviteCodeMapper.consumeOne` 条件 UPDATE 原子消费（行锁串行化，仅 有效+未过期+未绑定+未用尽 请求影响 1 行；单次码同 SQL 绑定 userId；used_count SQL 内自增），返回 0 即 `INVITE_CODE_EXHAUSTED`（20005）不创建用户；移除尾部 updateById；同事务回滚释放消费；③ 红 `TrialInviteCodeAtomicityIT` 2 failures（单次码 8 线程 3 轮 round 0 Expected size 1 but was 5；共享码 max_uses=3 12 线程 expected 3 but was 12）→ 绿 2/2、`TrialAuthServiceTest` 17/17、后端全量 **2681 tests** 0 failures/0 errors/0 skipped；真实 PG15 + Redis 7 同批 29/29（AuthFlowIT 6、GuardianConsentFlowIT 6、RedisAtomicityIT 8、PhoneVerificationRedisIT 3、TocRedisIntegrationIT 4）；④ 无 schema/API 形状/配置变更；隔离资源已清理；本地提交未推送；报告 `reports/trial-invite-code-atomicity-2026-12-29.md`
> **推送与生产部署登记（OPS-REL-007，DOC-198，2026-12-29）**：按负责人「批准推送 43679ace、63330d9a 并部署到生产」——① 推送 `eaa21b33..63330d9a`（43679ace/63330d9a），CI run `52443956646` success（单元 2681 tests、PG16.16 Flyway 50 迁移、TrialInviteCodeAtomicityIT 2/2、AuthFlowIT 6/6、RedisAtomicityIT 8/8，failsafe IT 57 全过，覆盖率 91%/90%）；② 生产回滚保护（backend 镜像 tag `local-pre-inviteatomic-20261229`、DB dump `mindsafe_20261229_115305.dump` 校验通过）后 rsync 同步 backend 源码并远程 compose build/up，新镜像 `sha256:7f77684b` 容器 healthy，加密启用 activeKeyVersion=1、回填 total=0；③ 生产定向验证（合成数据）：插入 2 个临时合成邀请码——单次码 8 线程并发注册 → 1 成功（200 code=0）+ 7 拒绝 400（1×20004 + 6×20005），DB used_count=1 且 bound_user_id 非空，重放 400 code=20004；共享码 max_uses=3 12 线程并发 → 恰好 3 成功 + 9 拒绝 400 code=20005，DB used_count=3 且 bound_user_id 为空，重放 400 code=20005；仅创建 4 用户/8 同意记录，DEMO2026 未使用；④ 清理：DELETE consent_records 8 / DELETE users 4 / DELETE trial_invite_codes 2，基线恢复 `users=4/toc_family_accounts=0/consent_records=0/audit_logs=3/trial_invite_codes=4/DEMO2026=100:0:active`；最近 10 分钟 ERROR 仅既有 SMS-DEV-ONLY 启动警示，5 容器 healthy；⑤ 仅部署后端，未改 .env/schema；未运行全量 smoke；报告 `reports/production-deploy-invite-atomic-2026-12-29.md`
> **设备绑定验证码失败计数与并发绑定原子性修复登记（TOC-053，DOC-199，2026-12-29）**：负责人「继续推进商用准备中可在本地完成的事项」——审查 `DeviceService.bind` 发现两处缺陷：① `@Transactional` 默认回滚使验证码错误分支的 `fail_count`/`locked_until` 更新随 `BizException` 回滚（3 次失败锁定失效）；② 无锁 `isBound` 检查 + `latestActiveCode` 仅锁最新行，双未使用验证码并发绑定时后到事务回落命中旧码再绑定成功（同一设备双 ACTIVE 绑定）；修复：`@Transactional(noRollbackFor = BizException.class)` + `requireDeviceForUpdate`（`SELECT ... FOR UPDATE` 设备行锁，bind/unbind/factoryReset 统一）；新增 `DeviceBindAtomicityIT`（红 2 failures：`expected: 1 but was: 0`、`expected: 1L but was: 2L` → 绿 2/2）；`DeviceServiceTest` 33/33、后端全量 2683 tests 0 failures/0 errors/0 skipped；真实 PG15 + Redis 7 批 31/31；无 schema/API 变更；隔离资源已清理；本地提交未推送；报告 `reports/device-bind-atomicity-2026-12-29.md`。
> **推送与生产部署登记（OPS-REL-010，DOC-204，2026-12-31）**：按负责人「批准推送 49804529、508b87fe 并部署到生产」——① 推送 `92e8e6f7..508b87fe`（c23500b9/49804529/508b87fe），CI run `52939489401` success（单元 2686 tests、PG16.16 Flyway 50 迁移、UsageCollectorPostgresIT 2/2、failsafe IT 66 全过、覆盖率 91%/90%）；② 生产保护：回滚 tag `mindsafe/backend:local-pre-usagecollector-20261231`（旧 `sha256:33f947ee…`）、备份 `mindsafe_20261231_173016.dump`（489,561 B，完整性校验通过，host 副本 600，host/volume md5 04646167…一致）、基线 `toc_family_accounts=0/toc_child_profiles=0/users=4/consent_records=0/audit_logs=5/trial_invite_codes=4/DEMO2026=0:100:1:active/parent_accounts=0/parent_student_links=0/device=0/device_bindings=0/device_bind_codes=0/device_operations=0/usage_events=0/model_call_logs=0`；③ rsync 仅 4 文件 md5 一致（UsageCollector.java 79c143f8…、UsageCollectorTest.java e25a46da…、UsageCollectorPostgresIT.java 1f76080b…、application-test.yml 57633881…），远程构建 `BUILD_RC=0` 新镜像 `sha256:d7baee751d4cf9e82d6458df18b65db2cba90cf81bf3e47f35a301d1d63bad69`，`up -d --no-build backend` healthy（启动 11.812s、加密 activeKeyVersion=1、回填 total=0）；④ 生产定时任务验证：等待部署后首个 30 分钟 cron 边界 `2026-12-31T10:00:00Z`，日志 since 09:31:45Z：ERROR=1（仅 SMS-DEV-ONLY）、INFO=23、WARN=204，`UsageCollector|Unexpected error occurred in scheduled task|PSQLException|BadSqlGrammar` 计数 0（部署前 48h 98 条），调度线程 10:00:00Z 活跃（AlertEventCollector/DegradationEventDetector/ServiceHealthProbe 按节奏 WARN）→ `collectLlmCalls` 生产执行成功；⑤ DB 只读复核 `usage_events=0/model_call_logs=0`（无 LLM 调用记录，0 组=预期）且其余基线一致；5 容器 healthy、外部 health/parent/toc_login 200；回滚素材保留；详见 `reports/production-deploy-usage-collector-2026-12-31.md`。
> **计量采集定时任务时间参数绑定修复登记（TOC-055，DOC-203，2026-12-29）**：负责人「批准推送 93c8a039、92e8e6f7 并部署到生产」部署后日志巡检发现既有生产缺陷——`mindsafe-backend` 日志 `2026-12-29T09:30:00.050Z` 定时任务 `UsageCollector.collectLlmCalls` 抛 `BadSqlGrammarException` / `PSQLException: Can't infer the SQL type to use for an instance of java.time.Instant`；根因：`UsageCollector` 两个定时任务（llm_call 每 30min、active_student_snapshot 每日 00:30）将 `java.time.Instant` 直接传 `JdbcTemplate.update`，pgjdbc 无法为 `Instant` 推断 SQL 类型；`UsageCollector.java` 最近提交 `da0f44bb`（2026-08-11，原始 `44a6032f`），非 TOC-054 变更；原单测 mock `JdbcTemplate` 未覆盖真实绑定、无 IT；影响 `usage_events` 从未写入、用量报表恒 0；修复：时间参数改 JDBC 4.2 `OffsetDateTime`（`windowStart.atOffset(ZoneOffset.UTC)`/`dayStart.atOffset(ZoneOffset.UTC)` 及窗口终点），SQL/窗口语义不变；`UsageCollectorTest` 改 ArgumentCaptor 断言 UTC `OffsetDateTime` 与 30min/1day；新增 `UsageCollectorPostgresIT` 2 例（真实 PG 聚合+窗口边界+幂等）红 2 errors → 绿 2/2；`application-test.yml` 补禁用 usage-collector cron；后端全量 2686 tests 0 failures/0 errors/0 skipped；真实 PG15（48/50 迁移）同批 21/21；无 schema/API/生产配置变更；隔离目录/PG 已清理；本地提交未推送；记录活跃学生快照口径与 design/07 差异待负责人决策；报告 `reports/usage-collector-instant-binding-2026-12-29.md`
> **推送与生产部署登记（OPS-REL-009，DOC-202，2026-12-29）**：按负责人「批准推送 93c8a039、92e8e6f7 并部署到生产」——① 推送 `164f08e1..92e8e6f7`（93c8a039/92e8e6f7），CI run `52490619302` success（单元 2686 tests、PG16.16 Flyway 50 迁移、DeviceStateAtomicityIT 5/5、DeviceBindAtomicityIT 2/2、RedisAtomicityIT 8/8、failsafe IT 64 全过、覆盖率 91%/90%）；② 生产保护：回滚 tag `mindsafe/backend:local-pre-devstate-20261229`（旧 `sha256:57326ae4…`）、备份 `mindsafe_20261229_172738.dump`（330,042 B，校验通过，权限 600）、基线 `toc_family_accounts=0/toc_child_profiles=0/users=4/consent_records=0/audit_logs=3/trial_invite_codes=4/DEMO2026=0:100:0:active/parent_accounts=0/parent_student_links=0/device=0/device_bindings=0/device_bind_codes=0/device_operations=0`；③ rsync 仅 4 文件 md5 一致（DeviceService.java 41029f1f…、DeviceMapper.java f9db305d…、DeviceServiceTest.java 2a2d79f5…、DeviceStateAtomicityIT.java cba2109f…），远程构建 `BUILD_RC=0` 新镜像 `sha256:33f947ee09f894e97b9b798f262e3b024b894f6602e81347f7d02807bdd3dbfd`，`up -d --no-build backend` healthy（启动 11.065s、加密 activeKeyVersion=1、回填 total=0）；④ 生产定向验证：合成 ToC 账号 + 5 台合成设备×6 并发首次上线每台 `[200,401×5]` 无 5xx、DB 行数=1 ONLINE_UNBOUND；device#0 绑定后 bind-code 400/10002「设备已绑定，无需生成绑定码」、带 token reportOnline 200 保持 ONLINE_BOUND/ACTIVE=1；Race A（unbind+6 并发 reportOnline）5 轮终态 ONLINE_UNBOUND/ACTIVE=0 且 race 后 bind-code 可再 200；Race B（bind+5 并发 reportOnline）5 轮终态 ONLINE_BOUND/ACTIVE=1；⑤ 清理临时数据最终快照与基线完全一致（SNAPSHOT_RESTORED=True，audit_logs=3），5 容器 healthy、外部 health/parent/toc_login 200；日志 ERROR=2（既有 SMS-DEV-ONLY + 既有 UsageCollector.collectLlmCalls 定时任务 PSQLException: Can't infer the SQL type to use for an instance of java.time.Instant，非本次变更，另立 TOC-055/DOC-203 本地修复）；回滚素材保留；详见 `reports/production-deploy-device-state-2026-12-29.md`。
> **设备在线状态回写与绑定态变更并发原子性修复登记（TOC-054，DOC-201，2026-12-29）**：负责人「继续推进商用准备中可在本地完成的事项」——承接 TOC-053 记录未改动相邻面：① `reportOnline` 无事务/无行锁，读 `status` 算 `bound` 后整行回写，与持设备行锁的 `bind`/`unbind`/`factoryReset` 交错丢失更新（bind 提交后被覆盖回 `ONLINE_UNBOUND`；unbind/factoryReset 提交后回写复活 `ONLINE_BOUND` → 无 ACTIVE 绑定却 `isBound=true` 永久无法再绑定）；② `createBindCode` 无锁与并发 bind 交错仍为已绑定设备生成明文验证码；③ 并发首次上线同时插入撞 `uk_device_code`/`uk_device_sn` 抛 `DuplicateKeyException`（500）；修复：`reportOnline`/`createBindCode` 改 `@Transactional` + `findDeviceForUpdate`/`requireDeviceForUpdate`（`SELECT ... FOR UPDATE` 设备行锁），首次注册改 `DeviceMapper.insertIfAbsent`（`INSERT ... ON CONFLICT DO NOTHING`，返回 0 时锁定重读并按既有 token 规则校验），`bound = isBound(device)`，状态回写与 `issueCredentials` 同事务提交；新增 `DeviceStateAtomicityIT`（5 例，TransactionTemplate 持未提交事务制造确定性交错窗口）红 5 failures → 绿 5/5；`DeviceServiceTest` 36/36、后端全量 2686 tests 0 failures/0 errors/0 skipped；真实 PG15（48/50 迁移）同批 19/19；无 schema/API/配置变更；隔离目录/PG 已清理；本地提交未推送；报告 `reports/device-online-state-atomicity-2026-12-29.md`
> **推送与生产部署登记（OPS-REL-008，DOC-200，2026-12-29）**：按负责人「批准推送 247c016c、422a81a5 并部署到生产」——① 推送 `c9d9826b..422a81a5`（247c016c/422a81a5），CI run `52469404200` success（单元 2683 tests、PG16.16 Flyway 50 迁移、DeviceBindAtomicityIT 2/2、AuthFlowIT 6/6、RedisAtomicityIT 8/8、failsafe IT 59 全过、覆盖率 91%/90%）；② 生产保护：回滚 tag `mindsafe/backend:local-pre-devbinding-20261229`（旧 `sha256:7f77684b…`）、备份 `mindsafe_20261229_150614.dump`（322,175 B，校验通过，权限 600）、基线 `device=0/device_bindings=0/device_bind_codes=0/users=4/audit_logs=3/DEMO2026=100:0:active`；③ rsync 仅 3 文件 md5 一致，远程构建 `BUILD_RC=0` 新镜像 `sha256:57326ae4d3c969ef6a43d01e53519aa4fe1e113ab8e9a963a799126936a425ed`，`up -d --no-build backend` healthy（启动 10.604s、加密 activeKeyVersion=1、回填 total=0）；④ 生产定向验证：合成 ToC 账号 + 临时合成设备 3 次错误码 → 400 code=10002（剩余 2→1→已锁定 5 分钟），DB `fail_count=3`、`locked_until` 非空，锁定期内正确码 → 400「验证码已锁定，请稍后再试」且绑定=0；双未使用验证码并发绑定 3 轮（独立设备）每轮恰好 1×200 code=0 + 1×400 code=10002（设备已绑定/验证码错误），DB ACTIVE 绑定=1、已消费码=1、状态 ONLINE_BOUND；⑤ 清理恢复基线 `toc_family_accounts=0/device=0/device_bindings=0/device_bind_codes=0/users=4/consent_records=0/audit_logs=3/trial_invite_codes=4/DEMO2026=100:0:active`，5 容器 healthy、ERROR=1（仅 SMS-DEV-ONLY）、外部 health/parent/toc_login 200；回滚素材保留；详见 `reports/production-deploy-device-bind-2026-12-29.md`。
> **parent-h5 覆盖率门禁本地验证登记（TOC-COV-001，DOC-158，2026-12-26）**：隔离 mktemp 副本执行 CI 同款 `vitest run --coverage` 退出 0，四维度均 ≥80% 门禁——Statements 91.39%（807/883）/ Branches 84.87%（550/648）/ Functions 86.93%（193/222）/ Lines 93.98%（765/814）；全量 28 文件 280 测试通过；仅验证 parent-h5，不替代后端/CI/Python 覆盖率门禁；无源码变更；未推送/部署/发布；报告 `reports/toc-parent-h5-coverage-verification-2026-12-26.md`
> **生产环境技术复建、备份/恢复演练、安全加固与真实环境 UAT 复测登记（OPS-PROD-001，DOC-159，2026-12-26）**：按负责人指令在远程独立项目 `mindsafe`（`/guju/mindsafe`）执行：① 同步本地 `2b5039f1` 最新 backend 代码并 docker compose build/up 重建 backend healthy（Flyway 50 迁移验证、schema 50 无变化）；parent-h5 隔离构建 tsc/build 通过后上传（远端 index.html md5 一致）；保留回滚 tag `local-pre-toc-20261226`、旧 dist `dist.bak-20261226`/tarball、初始 DB 备份；② 备份卷显式 `mindsafe_dbbackups`，手动备份 `mindsafe_20261226_214433.dump`（704K）完整性校验通过；安装 mindsafe crontab `0 2 * * * umask 077; BACKUP_VOLUME=mindsafe_dbbackups /guju/mindsafe/deploy/backup.sh >> /guju/mindsafe/logs/backup.log 2>&1`；隔离临时 PostgreSQL 恢复演练 `pg_restore --exit-on-error` 退出 0、计数一致并清理临时容器/卷；未触碰遗留 deploy_* 卷；REMOTE_BACKUP_HOST 未配置；③ logs/backups 权限 700、备份文件 600、.env 600；外部核查证书/HTTP→HTTPS/api 401/安全头，`/parent/` 缺 HSTS/XCTO/X-Frame-Options/Referrer-Policy 需 root nginx 修改；云安全组/WAF/SSH 需 root/云控制台（sudo 需密码）登记阻塞；④ UAT 复测 smoke 32/32、`toc-device-sim.py --wav` PASS=64 FAIL=0；复测后 DB 含 33 DISABLED 合成账号/0 profiles/users=6（正式对外前需负责人批准清理/换新库）；核心密钥 PRESENT、未修改/未轮换/未打印值；正式发布审批/合规/SMS/加密/硬件门禁仍按用户指示延后；报告 `reports/production-rebuild-ops-2026-12-26.md`；未 git push/deploy.sh
> **CI 两项失败修复登记（DOC-135，2026-12-20）**：按负责人授权修复——① `.github/workflows/ci.yml` 的 `backend-build-test` 固定 `runs-on: ubuntu-24.04`（`ubuntu-latest` 已为 26.04 无 `postgresql-client-16`）并输出 `pg_dump --version`；② `voice-service` torch/torchaudio `2.6.0`→`2.10.0`（+cpu）消除 CVE-2026-24747，同步 `requirements.txt`/`Dockerfile`/`deploy/scripts/prepare-funasr.sh`（torch CPU 源改官方 extra-index、修复 funasr 约束未加引号问题）；本地验证 voice-service pytest 56 passed/1 skipped、prepare-funasr-test 10/10、torch 2.10+torchaudio 2.10+funasr 1.4.29 import/resample/fbank 冒烟通过；推送 f44bc400 后暴露 frontend Trivy 高危（parent-h5 source-map-js；student-h5 adm-zip/sharp/source-map-js），已通过 package.json overrides + `npm install --legacy-peer-deps` 更新 lock 修复（student-h5 975 tests / parent-h5 233 tests + 双端 build 通过）；Docker Build Smoke 35min 超时（北美 runner 访问阿里云 apt 44kB/s）→ Dockerfile 增加 APT_MIRROR/PIP_INDEX_URL ARG（生产默认阿里云）并在 CI build-args 使用 deb.debian.org/pypi.org；CI run 50627655671 全部 13 job success；**远程 UAT voice-service 镜像 2026-12-20 已同步重建为 torch/torchaudio 2.10.0+cpu（image fc20d638d441，2.34GB）并验证 healthy + `/health` UP + 真实 WAV analyze 200（旧镜像回滚 tag local-pre-torch210-20261220）**；报告 `reports/ci-remediation-2026-12-20.md`
> **硬件终端固件全面实施与首次编译登记（DOC-134，2026-12-20）**：按项目负责人「全面实施 doing/100」指令，完成 doing/101 HW-001~007/010/011——SSE 流式分句 TTS 队列（`sentence_splitter`/`tts_player`）、全角标点/短句合并、`usage_limit` 休息态锁输入、中文字体（Noto Sans SC OFL 子集 16px 1bpp 6,897 字符）+ 中文 UI、未绑定页 deviceCode、SSE 事件补全、通信健壮性（修复 `esp_http_client_perform` 响应捕获为空、任务栈溢出、WiFi 重入、emotionTag 映射等）；ESP-IDF 5.4.5 首次 `idf.py build` 通过（app 1,630,736 B / 4MB 分区 61% 余量，merged-binary 0x710000 B，0 工程 warning）；宿主单测 63 checks、设备码脚本测试 8/8；**仍待连接硬件执行 HW-008/009/012 真机验证与 E2E-01~13**（报告 `reports/hardware-terminal-implementation-2026-12-20.md`）
> **toC 服务端发布就绪加固与多场景验证登记（DOC-133，TOC-UP-007，2026-12-20）**：按负责人 2026-12-20 指令，深度审计 2C 方案/实现并完整测试、多场景模拟（新增 12 类真实问题全部闭环：禁用账号 refresh 绕过/删除后 token 未失效/隐私删除 Redis 与 device_preferences 残留/跨家庭偏好泄漏/TOC 输出安全事件误通知教师与污染评估/TOC 情绪标签 L2 误报/家长预警去重边界与失败丢预警/设备签名 nonce 重放/入参校验/验证码爆破/周对比同档位判定/匿名 config pull 边界）；后端全量 **2631** 单测全绿；远程 UAT 重建 backend healthy 且 `voice-service` 启动 healthy（DashScope ASR + emotion2vec+ SER），增强 `tests/e2e/toc-device-sim.py --wav` **PASS=64 FAIL=0**（真实 WAV ASR、多孩选择、续期防重放、隐私删除令牌失效/偏好清零等）；TOC 业务表/Redis 残留清零；报告 `reports/toc-release-readiness-2026-12-20.md`；CI 两项既有失败与短信/加密发布门禁已登记待负责人决策。
>
> **toC 儿童陪伴 Phase B 服务端实施与远程验证登记（DOC-132，2026-12-19）**：按项目负责人「全面实施 102」指令完成 TOC-UP-006 服务端范围——`AUX_TOC_001` 会话观察提炼（`TocObservationService`，写既有 profile `toc_observations`，无新表/原文）、趋势/月报/完整周报接口（`trends` + `/assessment/weekly`）、孩子侧 L0~L4 `support_guidance` 与 `mode` 会话模式、预警渠道 `sendGuardianAlert`/阿里云专用模板配置/回显开关、隐私与稳定性加固（TOC 跳过学校质量评估、擦除补齐 quality_scores/model_call_logs、TOC 风险不误发教师通知、afterCommit 摘要、画像缺失不复活、LLM HTTP 60s 读超时 + 观察 30s）；发现并修复 5 类真实问题；后端全量 **2600** 单测全绿、远程模拟器 **PASS=46 FAIL=0**、`--keep` 专项核验观察落库与隐私删除无孤立画像；报告 `reports/toc-phase-b-2026-12-19.md`。
> **三项遗留待办实施完成登记（DOC-125，2026-08-14）**：① **B-04 设备上报 HMAC 签名（P1）后端侧完成**——DeviceSecurityService.verifyRequestSignature（HMAC-SHA256(body|ts|nonce) + ±5min 时间戳窗口 + 常量时间比对）+ reportOnline 下发 deviceSecret（固件签名密钥）+ 渐进式开关 MINDSAFE_DEVICE_SIGNATURE_MODE（OFF 默认/LOG 暴露未签名设备/ENFORCE 强制）+ heartbeat/status/voiceprint 三端点接线；40 用例全绿；固件侧 NST-HW-02 二期对接后置 ENFORCE 闭环（frozen/73 §九 同步）；② **B-05 生产加密启用就绪（P1 合规）**——V49 加密列容量迁移（toc_family_accounts.phone→96 / teacher_notes.content→TEXT，含 rollback）+ EncryptionBackfillRunner 启动自动回填存量明文（幂等四字段：message_summaries.content_summary / counseling_sessions.session_summary / teacher_notes.content / toc_family_accounts.phone，5 用例）+ scripts/gen-encryption-key.sh 密钥生成脚本 + .env.example/compose 透传；生产启用动作仍归 frozen/60 COMP-008 商业化门禁（置 true+配密钥重启即自动回填）；③ **DB-ROLLBACK-01（P2）闭环**——V39~V48 共 10 个迁移 down 脚本补齐（rollback/ 22 个）+ V49 自带 rollback，db-rollback-drill.sh check 配对 ✓，04 §5.5 违约记录改闭环；验证：后端全量回归 BUILD SUCCESS（service + api 全绿）
> **全文档代码一致性台账对齐登记（DOC-124，2026-08-13）**：3 路独立只读 agent 盘点 14 份主文档 + 本表 + 测试报告资产 vs 代码实态——54 项失实（A 级 27/B 级 26/C 级 11）全部回灌（详见 BEACON 2026-08-13 行）；**新增待办**：① **DB-ROLLBACK-01（P2）**：V39~V48 共 10 个迁移无 down 脚本，违约 04 §5.5 E-4「V34+ 新迁移必须带 down 脚本」承诺——补写 rollback/ 脚本 + 演练记录（回滚现由 restore.sh 备份恢复兜 底）；② **UI-TEST-009/010**：模板示例 ticket 未排期（A 系列已随 UI-TEST-015 落地，标记不再单独执行）；③ **UI-TEST-011~017**：报告已产出补登记（见 §二十九）；④  本机 target 目录 jacoco 陈旧残留报告（11.0%）勿作引用，覆盖率以 CI 报告为准。

> **doing/91 第四轮架构深化候选清单合并归档（DOC-117，2026-08-11）**：Q-001~010 全部议决闭环——Q-001（敏感类别双套）/Q-002（忽略名单）/Q-004（降级话术标记）/Q-010（脱敏单源）经代码核验已由后续轮次实施（DC-001/AD-003/fallback 标记/AUDIT-P1-15）+ Q-006/008/009 议决拍板（全局处理器唯一出口/N-004 已收敛维持分工/CI 分层维持现状 YAGNI）+ Q-005 实施（46cbaee）+ Q-003/007 冻结移交 frozen/91；最终态补充并入 03 §4.2（Q-004/Q-005，其余随原实施轮次已并入）；文件归档 his/91；doing 区仅剩 92。
> **doing/88 审计问题清单合并归档（DOC-111，2026-08-11）**
> **doing/89 认证与身份解析 SPEC 合并归档（DOC-112，2026-08-11）**
> **doing/88 无屏终端域架构深化候选清单合并归档（DOC-113，2026-08-11）**
> **doing/89 非 device 域架构深化候选清单合并归档（DOC-114，2026-08-11）**：N-001~013 全部议决闭环——N-001/003（DOC-112 SPEC 批次）+ N-004~011 实施（da0f44b：统计口径单源/时区统一/Spring 注入/requireConfirm 收编/画像注释分页/评分单次化/audio-utils 共享）+ N-005 评估闭环（接缝已存在）+ N-006/012/013 议决不实施（YAGNI/风险）；最终态并入 03 §5.3（认证，DOC-112 已并）；文件归档 his/89（与 his/89 SPEC 同号异题）；回归 后端 1096+454、前端 936+208+37+191 全绿；**
> **doing/87 M3 运行时档位联动合并归档（DOC-115，2026-08-11）**：RUNTIME-001~005 全部实施（9372844）——tts/voice 覆盖键消费（redis-py fail-open/funasr 未加载拒绝切换）+ 后端 TTL 7 天 + compose 透传 + /health 档位字段；最终态并入 03 §8.1；文件归档 his/87（与 frozen/87 LLM 成本跟踪同号异题）；AC-1~11 回归通过（AC-10 管理端一致性留部署后联调）；**
：AD-001~009 全部闭环——AD-002/004（e5b8c80+feed6c8）+ 本批 7 项（d7d4f05：AD-003 迁移一致性测试三向断言 / AD-006 声纹 Lua 原子状态机+脚本内归属校验 / AD-007 wrap/catch 收编 GlobalExceptionHandler+契约测试 / AD-001 reboot 审计补齐 / AD-005 偏好授权语义统一 / AD-009 admin-web VIEW_REGISTRY / AD-008 parent-h5 设备域统一 device.ts）；最终态并入 03 §5.2（一致性测试保障）；文件归档 his/88（与 his/88 审计问题清单同号异题，文件名可区分）；回归 后端 1096+456+520+12、前端 37+208+191+936 全绿；**：N-001/N-003 首要建议批次 8/8 AC 全部闭环——AC-89-01/02/03/06/07（805eacc/7de2b0a/f57c6af）+ AC-89-04/05 收尾（6297372：ParentIdentityResolver 统一双路径 + AuthProvider 接口四实现 + requireLinkedOnly 宽松专用 + ParentIdentityResolverTest 11 用例）；最终态并入 03 §5.3；文件归档 his/89（doing/89 候选清单 N-001/N-003 同步 ✅，其余 11 项待议决）；回归 service 1093 + api 454 + ai 520 全绿；**：AUDIT-DEEP-001~011 全部闭环（commit feed6c8 + code-review 追加项）——设备 token 4 段化+过期校验、reportOnline 回连认证+serverUrl 仅首次设置、pullConfig 绑定设备 token 校验、sys_config 运行时消费（sla-escalation.enabled）、Prometheus 编码统一、TTS engine 透传、language_mode 清理、公开端点 IP 限流、台账失实三连修（IGNORE_TABLES 16 表/页数 25→17/design-14 改记）；最终态并入 03 §5.2；文件归档 his/88（与 develop 线 doing/88 AD 候选清单同号异题，文件名可区分）；回归 service 1093 + api 443 + ai 520 + tts 95 + voice 40 全绿；**（**后台管理端 AdminConsole 议决登记（DEC-007，2026-08-09）**：doing/83 待议决点按建议方案全部落定——R-1 独立 platform_admin 表 + 独立登录端点（方案 A）/ R-2 P0 只读展示 + SSH 人工（方案①）/ R-7 ops_admin 仅看聚合数据 / R-8 独立 token 前缀 PLATFORM_ / M4 usage_events 采集层先行落地（frozen/38 同步登记）；R-3/R-4 留待 P1/P3；R-6/R-9~R-12 照设计执行；doing/83 正文同步更新（§5.4/§5.6/§6.8/§10/§12 议决状态落定）；**后台管理端 AdminConsole 设计方案登记（DOC-086）**：doing/83 生成——深度调研同类产品（教育 SaaS ClassIn/希沃、通用 SaaS 三后台模型与中台标准模块、心理健康 SaaS 橙星云/心大陆/心灵伙伴、计量计费模式）+ 代码实态盘点（5 个平台 Controller 复用 + 监控体系 + 降级机制 + 缺口 7 项）→ 完整方案：M1 系统配置管理（配置注册表 sys_config + 变更留痕，不引入新配置源）/ M2 系统应用监控（服务拓扑 UP/DEGRADED/DOWN 三态 + 指标看板 + 告警中心 + 部署历史 + service_health_snapshots）/ M3 服务切换降级监控（降级矩阵可视化 + 手动切换运行时覆盖键 + degradation_events，联动 ResilientChatModel/TTS 三级/ASR/SER/VoiceDegradationPolicy）/ M4 租户计量计费（usage_events 计量→rate_plans 计价→subscriptions/billing 计费三层，对齐 design/07 99/159/259 定价，4.3~4.6 设计冻结待 frozen/38 解冻议决）/ M5 租户管理（生命周期 + 配额接线 + 详情钻取）/ M6 平台基础（platform_admin 四角色）/ M7 提示词与内容配置中心（可视化编辑 + 审核发布流 + 门禁可视化 + 安全话术只读）/ M8 业务信号与预警处置监控（跨租户风险全景 + SLA 时效监控 + 逾期升级 + 通知兜底台账 + 业务级告警规则）/ M9 知识库与内容管理 / M10 通知渠道与触达管理 / M11 数据安全与合规中心 / M12 运营洞察；页面风格对齐 doing/75 青屿设计体系（§8.1~8.9：令牌复用/状态色语义映射/布局/组件/图表/暗色/无障碍）；新增表 10 张（含 sla_escalation_log、prompt_versions.status）；API 4 域 12 节；admin-web 前端新建（**17 个业务页面**，2026-08-11 实态修正 AUDIT-DEEP-006：App.tsx 实查 17 页，原登记 25 失实）；实施四期 P0 底座→P1 配置与业务核心（M7/M8 用户核心需求）→P2 治理深化→P3 商业化与合规（冻结）；开放问题 R-1~R-12；**Browser Agent 三端 Web 界面自动化遍历测试设计登记（DOC-085）**：doing/82 生成——30 场景案例（S-01~10 学生端 / T-01~08 教师端 / P-01~06 家长端 / L-01~06 三端联动）+ **C-01~07 对话窗口专项**（2026-08-09 补充：语音性能基线/转写准确性/长语音成功度/唤醒灵敏准确/上下文记忆/暖场能力/超时降级等待唤醒，语音类由 SKIP 升级为三层自动化——L0 服务级 API + L1 本地真链路（唤醒词纯前端 whisper 本地推理，test compose 可测）+ L2 降级路径，假麦克风注入 `--use-file-for-fake-audio-capture`）+ **执行补充（2026-08-09）**：目标环境切换 https://yun.gxjugu.com/ 实际部署实例（HTTPS）+ 实际账号（教师 李老师/12345、学生 开心/1234、家庭码 GHH63G 家长首次注册 13814092745）+ 账号/测试数据按需创建与后台脚本预置授权 + **UAT 环境定义（2026-08-09）**：yun.gxjugu.com 为 UAT 测试环境，全部测试数据，系统范围内自由创建/修改/删除、无需恢复，最高权限，边界=仅限本系统范围（§3.2 权限定义）+ 遍历执行纪律 8 条（视觉全控件识别/已操作状态集合防循环/BFS 弹窗闭环/四类异常检测/深度 8 步数 200 超时停止/每步截图实时附件/报告三件套/窗口隔离）+ 每场景 Browser Agent 提示词 + 问题登记规范（reports/browser-test/ISSUES-<端>.md，BUG-<端>-<场景>-<序号> [P0-P3] 状态机 OPEN→FIXED→VERIFIED→REGRESSION）+ 修复-部署-复测闭环（每端 3 轮上限，收敛定义 P0=0 且 P1=0 且 P2/P3 未关闭 ≤3），ticket UI-TEST-001~008 见 §二十九，承接 R-4（Playwright 预留态登记，DOC-082）；**doing 子文档合并归档（DOC-072）**：doing/76 全项目深度审计整改（T1 BEACON 数字修正 / T2 删 counseling-tenant 僵尸目录 / T3 危机热线配置化（`mindsafe.safety.crisis-hotline` 注入，环境变量 `MINDSAFE_CRISIS_HOTLINE` 可覆盖，缺省回退常量）/ T4 Controller 禁 Mapper 分层纪律（12 Controller、58 处 Mapper 下沉领域 Service，纪律钩子 code-engineering §3.5 + check-commit.sh）/ T5 SessionState Lua 原子化；1783 单测全绿）最终态并入 **03** §3.3（分层纪律）+ **09** §5.14.3（热线配置化），文件归档 design/his/76（只读溯源），doing 区清空（仅 .gitkeep），DESIGN-OVERVIEW v6.2、BEACON 演进日志同步登记；**TEST-006 完成登记（DOC-058）**：前后端契约测试三层防线落地——L1 ContractOpenApiIT 端点全量入文档、L2 gen-openapi-snapshot.sh 快照生成入库、L3 前端契约测试；修复 MoodCheckResult 契约漂移；**冻结专题登记：量表施测接线 frozen/59、商用发布合规与备案 frozen/60、外部服务接入与配置 frozen/61，DEC-006 并入 frozen/41**，相关任务行置 🔒 冻结；**2026-08-05 冻结范围扩展**：P2 商业化（BIZ-004/BIZ-006/BILL-002/BILL-003）归 frozen/38、部署升级（OPS-006/PERF-003/DEP-011~016）归 frozen/42、无状态化（PERF-005/STATE-001~005）归 frozen/40、信创（BIZ-005/DBAD-001~006/RISK-004）归 frozen/41、家长端小程序（AUTH-022/PARENT-WX-001~006）归 frozen/43、量表版权门禁（SCALE-003）归 frozen/34、效果量化 A/B（PROF-020/AB-003）归 frozen/39、design/32 商用发布前置归 frozen/60、M4 里程碑冻结跟踪（前置 frozen/60/61）；**远期规划冻结**：COMP-008（WebAuthn，**2026-08-06 起 AUTH-034 同事项一并冻结，远期再考虑**）、UX-003（多语言）、UX-004（无障碍）、PROF-022（初高中适配）纳入冻结规划；**AI-009（心理量表数字化）2026-08-06 纳入冻结专题管理**（施测接线 frozen/59、版权门禁 frozen/34，计分引擎已开发完成待解冻接线）；**作废登记**：DOC-051（QuickStart 指南）、DEC-004（3 版建设方案主版本确认，决策意义已消失）+ RISK-005 关闭；**状态确认**：AI-007/AI-008/PROF-021/UX-005/ORCH-008 核实完成（代码接线验证）、WAKE-012/33 标注完成、审计缺口统一 P2 级；历史：审计问题清单 A/C/D/E 修复闭环 DOC-055、独立 agent 深度审计 DOC-054、设计文档一致性全面核对 DOC-056（编号消歧，原 DOC-053）、设计文档全面更新 DOC-052、2026-07-28 设计文档整体规整 DOC-025、2026-08-01 §二十五 配置统一纳管、2026-07-29 独立审计校正）；**2026-07-28 DATA-005 方案冻结（frozen/62）**：研究数据脱敏导出（IRB 兼容）方案架构审查定稿并冻结归档——4 深化候选（导出管线/伪名化模块/加密接缝/保留豁免）+ 主 Seam（ExportRequest→ExportResult），DATA-005 两处登记置 🔒 冻结，解冻触发=启动学术合作/IRB 合规流程前；**2026-08-05 doing 子文档合并归档（DOC-059）**：doing/58（O 专题过度设计收敛）分主题并入主文档 03 §2.7/04 §6·§8/06 §3.3/10 §2.6·§2.12，doing/59（前后端契约测试 TEST-006）并入 05 §8.6，两文件归档 design/his/，DESIGN-OVERVIEW v5.2 新增 §2.3 已合并子文档对照、冻结区扩展至 12 份（+59/60/61/62）；**2026-08-06 doing 子文档合并归档（DOC-060）**：his/61~70（ARCH-001~010 深度审计治理系列）全部并入主文档 03/02/04/05/08/09/12（各节落点见 DESIGN-OVERVIEW §2.3），十文件归档 design/his/，doing 区清空仅剩 .gitkeep；主文档版本头同步（03/04 v3.2、02/05/08/09/12 v3.1），DESIGN-OVERVIEW v5.3；**2026-08-06 深度审计问题清单登记（DOC-061）**：4 路独立 agent 交叉审计（后端/前端三端/工程化部署/设计一致性）问题清单落 doing/71（AUD-001~071：P0×4 含声纹跨租户比对与 CD 链路三处硬断裂、P1×9、P2×27、P3×19、僵死代码×9、过度设计保留 3 项），声纹免密登录非过度设计（儿童最优入口，后续默认本地模式，项目负责人裁决）、EntitlementFilter 归 frozen/38 不纳入；修复任务后续统一排期（批次 A~E 见 doing/71 §10），DESIGN-OVERVIEW v5.4、BEACON 演进日志同步登记；**2026-08-06 doing 子文档合并归档（DOC-062）**：doing/63 LLM 主备配置通用化并入 06 §3.4（03 §配置示例、04 §3.2/§11 旧命名引用同步更新）、doing/64 ENCRYPTION_KEY 启用开关并入 06 §3.5（07 §5 映射已含）、doing/65 部署配置统一待办清单并入 04 §14（切换执行记录/教训/回滚通道/配置统一要点），三文件归档 design/his/（与 develop 线 63~65 同号异题，文件名可区分），doing 区仅剩 doing/71；DESIGN-OVERVIEW v5.5、BEACON 演进日志同步登记；**2026-08-06 批次 D 完成登记（DOC-061 批次 D）**：AUD-063~071 僵死代码清理全部闭环（RecurrenceCalculator 显式冻结 + 台账补登记 03 §4.2.1；storage.ts 安全封装全量接入——VoiceConsentDialog/VoiceCallConsentDialog/WelcomeGuide/RelaxationExercises/useVoicePersona，生产代码裸 localStorage 清零；LoginPage 重复动态 import 已删；wakeWord.ts 矛盾注释重写；scripts/archive、tts-wheels、tmp/*.patch、e2e 残留全部验证无残留），AUD-060~062 议决落定（双部署通道 CD 为主 deploy.sh 仅限紧急热修→DEPLOY-GUIDE Step 7 改述；备份三层保留不收敛 + cron 已由 AUD-032 接线；声纹 remote 链路保留已加固、local 默认），doing/71 §7/§8 状态更新；DESIGN-OVERVIEW v5.6、BEACON 演进日志同步登记；**2026-08-06 架构深化候选清单登记（DOC-063）**：improve-codebase-architecture 全量架构审查（3 路并行 agent：后端 Java/前端三端/Python 与部署链路）候选清单落 doing/72（DC-001~012：Strong×5——风险分级单一类别源/备份 cron 断裂/配置透传契约/双部署通道/认证传输三端收敛；Worth exploring×6——声纹域下沉/声纹注册 hook/情绪五处收敛/唤醒词模型加载器/会话编排策略下沉/音色引擎适配器；Speculative×1——ChatRoom 神组件规则抽离）+ Top recommendation（DC-001 为深化起点，DC-002 备份断裂属故障级先行排障）+ 台账失实 3 处附注（AUD-061 备份 cron 路径断裂、his/57 P8 仅修非 prod、ARCH-003 类别/情绪收敛未竟）；DESIGN-OVERVIEW v5.7、BEACON 演进日志同步登记；**2026-08-07 取消 CD 决策登记（DOC-063）**：**决策反转（AUD-060）**——已实际部署到环境，决定取消 GitHub CD，只做 CI（质量门禁）；发布与部署统一走真实环境（deploy.sh 唯一通道：rsync 源码 + 服务器本地构建）。背景：CD 镜像 pull 模型在 3Mbps 带宽下 voice 2.26GB 全量 36min+ 且 GHCR 抖动整次失败，14 个坑（触发断裂/大小写/重试/健康探针/并发/顺序 bug）成本远超收益；doing/72 方案与 SPEC 落 design/doing/；cd.yml 已删除；deploy.sh 增强（build 重试 3 次 + CD 残留 IMAGE 变量自动清理 + 头部议决注释反转）；DEPLOY-GUIDE §二/Step 5-7/secrets/文件清单/镜像加速全面改写；doing/71 AUD-002/004/009/035/053 关闭、AUD-003 降 P2、AUD-060 反转；CI 零改动（无镜像构建）；重新引入 CD 演进条件见 doing/72 §2.4（frozen/42 挂账）；**2026-08-07 台账修正登记（DOC-064）**：doing/71 AUD-061（备份 cron 路径断裂）、his/57 P8（仅修非 prod compose）、ARCH-003（类别/情绪收敛未竟）三处附注落台账（追加修正记录不改历史结论）；**2026-08-07 DC-004 去向登记（DOC-065）**：doing/72 候选 DC-004 双部署通道经 YAGNI 议决未纳入实施，已由 doing/71 §7 AUD-060 批次 D 单独处理完毕（2026-08-06 议决：CD 为主、deploy.sh 仅限紧急热修，DEPLOY-GUIDE Step 7 第 3 点改述），doing/72 总览/§5/SPEC 范围三处去向互链；**2026-08-07 doing 子文档合并归档（DOC-066）**：doing/72 架构深化候选清单（DC-001~012：11 项实施落地——DC-001 风险分级单一类别源/DC-002 备份 cron 排障/DC-003 配置透传契约/DC-005 认证传输共享模块/DC-006 声纹域下沉/DC-007 声纹注册收敛/DC-008 情绪收敛/DC-009 唤醒词模型加载器/DC-010 会话编排策略下沉/DC-011 音色引擎适配器/DC-012 ChatRoom 规则抽离 + DC-004 移交 AUD-060）最终态并入主文档 03/04/08/09/10（各节落点见 DESIGN-OVERVIEW §2.3），文件归档 design/his/72，doing 区仅剩 doing/71；主文档版本头同步（03/04 v3.3、08/09 v3.2、10 v3.1），DESIGN-OVERVIEW v5.8、BEACON 演进日志同步登记；**2026-08-07 doing 子文档合并归档（DOC-067）**：doing/71 深度审计问题清单（DOC-061，AUD-001~071）批次 A~E 全部闭环（AUD-001~004 P0×4、AUD-005~013 P1×9、AUD-014~040 P2×27、AUD-041~059 P3×19、AUD-060~062 议决、AUD-063~071 僵死代码），文件归档 design/his/71，doing 区清空（仅 .gitkeep）；合并前同步修正：03/SystemConfigProperties 声纹阈值 0.55 失实→0.70（AUD-001 对齐单一事实源）、VoiceprintVerifyService 装配缺陷（构造器 @Value 注入）、AUD-043 分页改造测试回归（10 测试类 selectPage mock 同步，surefire 858+355 全绿）；DESIGN-OVERVIEW v5.9、BEACON 演进日志同步登记；**2026-08-07 台账修正登记（DOC-068）**：his/72 头部状态字段失实附注——`design/his/72_架构深化候选清单_方案与SPEC.md` 头部仍为「⏳ 待议决（12 个深化候选已定稿，待选定后进入设计细化与实施）」，未随 DOC-066 归档同步更新；事实：DC-001~012 归档前已全部实施完成（11 项实施 + DC-004 移交 AUD-060），最终态落点 03 §2.3.2/§2.7.2、04 §3.2.1/§5.6/§8.1、08 §3.9、09 §5.13、10 §6.14/§7.6.4（与登记一致）；his/72 只读溯源不改文件，溯源以落点章节为准（追加修正记录不改历史结论，照 DOC-064 模式）；DOC-066 归档发起经项目负责人确认，流程合规；**2026-08-07 doing 子文档合并归档（DOC-069）**：doing/72 取消CD收敛部署通道（DOC-063，2026-08-07 决策反转 AUD-060——取消 GitHub CD 只做 CI，deploy.sh 唯一发布通道）最终态并入 04 §4·§5.1~5.7（镜像策略/两段式流程/CI 含 G1-G4 优化/CD 取消/secrets 标注/发布通道/演进条件）+ 03 §9（部署架构 CI/CD 行），文件归档 his/72_取消CD（与候选清单同号异题，文件名可区分），doing 区清空（仅 .gitkeep），主文档版本头同步（03/04 追加 2026-08-07 同步），DEPLOY-GUIDE 实施期已同步，DESIGN-OVERVIEW v6.0、BEACON 演进日志同步登记；**doing 子文档合并归档（DOC-070/071，2026-08-07）**：doing/73 家长端 Taro 迁移 P0 并入 12（适用对象/最新口径/分阶段表/框架表 4 处）+ 08 §4.1 家长端技术形态行 + frozen/43 实态注记 + his/26 修正说明追加，doing/75 家长端老师端风格统一并入 08 §4.1（形态 token 变量名/保留项更新：紫 #722ed1 已收编、BigScreen 复核保留/页面级统一记录），两文件归档 his/73、his/75，doing 区清空（仅 .gitkeep），DESIGN-OVERVIEW v6.1、BEACON 演进日志同步登记；**架构深化候选清单第三轮登记（DOC-074，2026-08-08）**：improve-codebase-architecture（参数：已经审计过的部分排除在外，剩余部分审计）候选清单落 doing/79——排除基线 DC 系列/B·F·D 系列/AUD 系列/DOC-072 T1-T5/ARCH 系列，22 新候选（BA-01~08/FA-01~08/DA-01~07，Strong×4/Worth×9/Speculative×9）全部代码级复核实锤，Top 3 深度 SPEC 定稿（BA-02 导出周报越权 / DA-01+DA-07 镜像漏拷+CI 构建冒烟 / FA-01 风险等级单源），doing 区：78 + 79；**2026-08-08 doing 子文档合并归档（DOC-075）**：doing/78 架构深化候选清单续（DOC-073 拆出 13 未议决候选 B2-B6/F3-F6/D2-D6）14 候选七批全部实施——B2 nudge 配置单源（NudgeProperties）/ B3 RedisChatMemory 收编 / B4 文案模板化（style 9 性别风格 + fallback 兜底）/ B5 TeacherService 分页安全化 / B6 情绪文案收编（EmotionVocabulary 权威词表 + 消费点未知兜底）/ F3 usePolling / F4 emotionMeta 共享模块 / F5 browserSpeak 复用 / F6 麦克风会话模块 / D2 voice 测试补全（dashscope ASR e2e）/ D3 透传契约泛化 / D4 deploy.sh retry 收敛 + load_env_var 单点 / D5 tts health DEGRADED 消费 / D6 restore.sh 参数化 + setup-server GHCR 清理；全量回归后端 1383 + 前端 1221 + Python 110 全绿；code-review 修正 dashscope 子模块导入（High-1）；文件归档 design/his/78（只读溯源），doing 区仅剩 doing/79；DESIGN-OVERVIEW v6.5；**doing 子文档合并归档（DOC-076，2026-08-08）**：doing/79 架构深化候选清单第三轮（DOC-074）23 候选五批全部闭环——批次 A：BA-02 导出越权收敛 + DA-01 tts 镜像修复 + DA-06 prepare-models 前置校验 + DA-07 CI 构建冒烟；批次 B：FA-01 风险等级单源 + FA-08/FA-03/FA-04/FA-02/FA-05；批次 C：BA-01 TTS 假 API 删除 + BA-03 mood-check 落库 + BA-04 摘要策略单点化 + BA-05 groundedness 伪信号删除 + BA-07 浅模块收敛 + BA-08 告警接线；批次 D：FA-06 ChatRoom 面板抽离 + DA-02 voice 就绪消费 + DA-03 metrics 共享；批次 E 议决：DA-04 发布后置冒烟门禁（方案 B）+ DA-05 shell 测试入 CI；BA-06 已并入 frozen/38 不再单独跟踪（EntitlementFilter 权益映射，2026-08-08 项目负责人指令）最终态并入 03 §2.3.3·§4.2.1 / 04 §5.2·§5.6·§9.2~9.3 / 08 §2.5·§2.6·§4.1·§5.5，文件归档 design/his/79（只读溯源），doing 区清空（仅 .gitkeep）；DESIGN-OVERVIEW v6.6、BEACON 演进日志同步登记；归档发起经项目负责人确认（2026-08-08）；**doing 子文档合并归档（DOC-077，2026-08-08）**：doing/80 部署计时与监控模型（部署可观测性）——12 部署步骤毫秒计时（dm_start/dm_end，python3 取时）+ 固定格式汇报（组件/结果/总耗时/步骤明细条形图/信号/建议/日志路径，trap EXIT 统一出口成功失败均输出，失败步骤自动推导）+ 结构化日志 logs/deploy/deploy-<ts>.log（统计段 deploy_result/step_*_ms/signal 供基线解析）+ 监控模型（最近 10 次基线 mean/p90/max → 绝对+相对阈值判定 → OK/WARN/CRITICAL 信号，失败强制 CRITICAL）+ 自动修复完善（L2 rsync 降速自愈 / L3 builder 清缓存自愈 / L4 失败模式知识库 6 特征指引）+ .deploy-state 统计快照；新库 deploy/scripts/deploy-metrics.sh（独立可测），tests/unit/scripts/deploy-metrics-test.sh T1-T12 全绿（CI 七件套自动拾取）；最终态并入 04 §5.8，文件归档 design/his/80（只读溯源），doing 区清空（仅 .gitkeep）；DESIGN-OVERVIEW、BEACON 演进日志同步登记；归档发起经项目负责人确认（2026-08-08）；**doing 子文档合并归档（DOC-078，2026-08-08）**：doing/81 部署日志审计与回归分析（部署过程审计标准化）——每次部署结束 trap EXIT 链第二步自动审计（与退出码无关，失败部署同样审计）：窗口解析最近 10 次 deploy-*.log → 回归规则表 R1-R6（R1 步骤耗时回归复用 dm_judge 且基线排除本次日志防自污染 / R2 成功率 <80% WARN <60% CRITICAL / R3 失败模式聚类 DM_DIAG_FEATURES 计数 ≥3 / R4 最近 5 次连续 3 次上升趋势 / R5 非 OK 信号 ≥50% / R6 有汇报缺统计段 >2 份）→ A1 日志轮转（上限 50 份）+ A2 修复指引；固定格式审计报告全文落盘 logs/deploy/audit-<ts>.md + 终端摘要 5 行；新库 deploy/scripts/deploy-audit.sh（依赖 metrics），tests/unit/scripts/deploy-audit-test.sh T1-T12 全绿（CI 八件套自动拾取）；最终态并入 04 §5.9，文件归档 design/his/81（只读溯源），doing 区清空（仅 .gitkeep）；DESIGN-OVERVIEW v6.8、BEACON 演进日志同步登记；归档发起经项目负责人确认（2026-08-08）；**doing/80 与 doing/81 第四轮实施完成登记（DOC-079，2026-08-08）**：doing/80 深度审计问题清单第四轮批次 A（SPEC-A1~A6 P1 六项：B-01 预警班级范围下推 SQL + 导出独立上限 5000 / D-01 prod 端口 127.0.0.1 / D-02 restore 停服 + 演练指引 / D-03 DEPLOY-GUIDE cron 路径 + 防回潮断言 / F-01 teacher-web 暗色 token 覆盖层 / F-02 测试计数回写 1237）+ 批次 B（SPEC-B1~B7 台账失实群：his/79 修正 + design/03 落点 / 声纹阈值四文档 0.70 / 告警 10 条 / 覆盖率三概念 / verify-config-passthrough 入 CI / design/02 多租户表述 / 死目录清理 + README/STRUCTURE）全部闭环；doing/81 架构深化候选清单第四轮批次 A（BA-09 nudge Redis 单一真值源 + 并发测试 / BA-10 消息读取单点化 + SessionSummaryUpdater 收编 / BA-11 CounselingSessionStore 仓储 + 10 用例 / DA-08 config_loader diff 门禁 / DA-09 模型名单一事实源 / DA-10 Dockerfile ARG 拆除 / DA-11 deploy-lib 纯函数 + 测试）全部闭环；全量回归：后端 BUILD SUCCESS（counseling-api 352 含 3 遗留用例同步 getAlertsForExport）+ 前端 1237（884/228/125）+ Python 118（78+40+1skip）+ shell 十二件套全 PASS；doing/80、doing/81 状态标记已实施待合并归档（与 his/80 部署计时、his/81 部署审计同号异题）；批次 C/D（P2/P3）待排期；R-1~R-7 已议决（DOC-080，2026-08-08）；BEACON 演进日志同步登记；**doing/80 第四轮全面闭环（DOC-081，2026-08-08）**：doing/80 批次 C（P2 十项：TTS 文本上限+限流注册 / 统计日边界 Asia/Shanghai / exportSession HTML 转义 / 声纹 embedding 校验 / noImplicitAny 分端推进 / parent request 收敛 / hex 收编 token / teacher 存储安全封装 / JWT UTF-8 解码 / 静默 catch 补日志）+ 批次 D（P3 十九项：后端 B-10~B-19 / 前端 F-10~F-16 / 工程化 D-13~D-21 含 rollback 健康检查与僵尸卷清理）+ R-1（镜像加速源改阿里云 ACR）/ R-2（test compose 本地构建，AUD-003 确认闭环）/ R-4（Playwright 预留态登记）/ R-7（干预话术 TEMPLATES 下沉 service 层）+ doing/81 FA-16（承接 R-3：删 emotionLabels 垫片 + shared 测试入 CI，teacher-web 233 全绿）全部实施完成；doing/80、doing/81 状态段同步标记；详见 BEACON 设计演进日志 2026-08-08；**doing/80 合并归档（DOC-082，2026-08-08）**：doing/80 深度审计问题清单第四轮（批次 A~D + R-1/R-2/R-4/R-7 + FA-16 全部闭环）最终态并入 **02**（D-12 多租户行级隔离）/ **04**（D-01 端口收口·R-1 ACR 加速·R-2 test compose·D-02 恢复停服·D-10 verify-config 入 CI·D-13 rollback 健康检查·D-19 rsync 模型同步）/ **05**（D-06 覆盖率口径·R-4 Playwright 预留态）/ **06**（B-05 嵌入向量契约·B-07 阈值单值）/ **11**（R-7 话术模板下沉），文件归档 design/his/80_深度审计问题清单（与 his/80 部署计时同号异题，文件名可区分），doing 区仅剩 doing/81（批次 B/C 待议决）；DESIGN-OVERVIEW v6.11、BEACON 演进日志同步登记；**doing/81 批次 B/C 实施完成（DOC-083，2026-08-08）**：批次 B（FA-10 SpeechRecognition 共享装配层 / FA-12 RemoteConfig 删未消费键 / FA-14 VoiceStatusHint 收敛 / FA-15 端点常量表 / BA-14 MoodCheckService 下沉 + DTO / DA-12 $REMOTE_DIR 统一拼接 + 测试 / DA-13 nginx 双事实源消除（议决 a+b：prod 死资产删除 + host/ 版本化位 + sync_host_nginx 上传门禁）/ DA-14 config.yaml 兜底诚实化 + 启动契约 fail-fast）+ 批次 C（BA-15 TenantContextTaskDecorator + TextUtils 公共化 / FA-17 两接线 hook fake-timers 测试 / DA-15 entrypoint 感知 SER_ENABLED）全部闭环；全量回归：后端 Maven 7 模块 BUILD SUCCESS + 前端 928/205/127 + Python 83/40+1skip + shell 十四件套全 PASS；冻结主文档同步（design/04 七处 + design/07 一处 + STRUCTURE.md）；详见 BEACON 设计演进日志 2026-08-08（DOC-083）；**doing 子文档合并归档（DOC-084，2026-08-08）**：doing/81 架构深化候选清单第四轮（DOC-079+081+083，批次 A~C + FA-16 全部闭环）最终态并入主文档 03（§2.3·§3.3·§5.3）/ 04（§3.1·§5.2·§5.6）/ 05（§8.6.1）/ 06（§3.1·§4.0·§5.2·§5.2.1）/ 08（§2.5）/ 09（§3.9）/ 10（§6.2）/ 11（§13.3），各主文档头部追加 2026-08-08 同步行，文件归档 design/his/81_架构深化候选清单第四轮（与 his/81 部署审计同号异题，文件名可区分），doing 区清空（仅 .gitkeep）；DESIGN-OVERVIEW v6.12、BEACON 演进日志同步登记；**doing 子文档合并归档（DOC-087，2026-08-10）**：doing/82 三端 Web 界面自动化遍历测试专题全部收敛（Browser Agent 30 场景 + 对话专项 C-01~07，P0/P1=0、P2/P3=0；学生/教师/家长端问题复测 VERIFIED；报告 reports/browser-test/SUMMARY.md + UI-TEST-003~007 + ISSUES-*；design/05 §8.6 同步 Browser Agent 落地行），文件归档 design/his/82，DESIGN-OVERVIEW v6.15、BEACON 演进日志同步登记；**新增 14 号主文档·后台管理端设计（DOC-098，2026-08-10）**：项目负责人要求「在 13 个综合设计文档中增加并列板块」→ **design/14 改记（2026-08-11 实态修正 AUDIT-DEEP-007）**：design/14 主文档未落地（仅 his/14 历史版 + his/83 设计态），引用改指 `his/83_后台管理端AdminConsole设计方案.md`（承接设计态 + P0~P3 四期 29 ticket 代码实态：M1~M12 对照/数据模型/口径修正）；主文档联动 01/02/03/07 已追加实施态标注，引用指向 his/83；**新增 15 号主文档·自动化测试设计（DOC-099，2026-08-10）**：三端测试方案（his/82）升级为四端可复用资产 design/15（补充管理端 A-01~14 场景 + SPEC AC-15 + 三端缺口补充）；任务跟踪外置（ticket 由 design/15 §十 生成，本轮不登记执行 ticket）
> 
> 本表用于跟踪项目各阶段任务的进度和责任人。

---

## ⚠️ 审计校正（2026-07-29，项目负责人授权全面修复）

> 独立架构审计（三路并行 agent 交叉印证）结论：**测试全绿 ≠ 功能存在**。91 组件中 43 个为孤儿（生产入口不可达），真实交付面约为台账声称的一半。综合评分 2.8/10，No-Go。本表就此校正。

**状态图例（新增）：**
> - ✅ 已完成 = 已实现**且已接入生产入口**（Controller/Filter/@Scheduled/装配链可达）
> - 🟧 **已编码未接线**（态③）= 代码与单测存在，但从生产入口不可达，线上不生效——**不得计为完成**
> - ❌ 名不副实 = 声称完成但核心机制缺失/失效

**本轮修复批次（fix-01~12）：**
> fix-01 台账重标（本节）→ fix-02 删世界B → fix-03 加密接线(R-01) → fix-04 监护人同意门禁(R-03) → fix-05 SLA兜底(P-05) → fix-06 多租户拦截器(P-02) → fix-07 弱口令fail-fast(R-04) → fix-08 TLS(R-02) → fix-09 种子数据V27清理(R-05) → fix-10 CI修真(Q-01/Q-03) → fix-11 全量回归+文档同步 → fix-12 孤儿组件逐个裁决。
>
> **fix-13 剩余审计问题收官（2026-07-28，16 项全闭环）**：P0-2 限流恒 false 修复+单测 → P0-3/P1-8/P2-16 V32 迁移+密文预算截断+session_summary 加密+_enc 清理 → P0-5 SMS_PROVIDER 默认值统一+logging 醒目标记 → P1-10 监控告警体系（alert-rules 8 规则+Alertmanager 企微应用消息+tts/voice Python metrics 埋点）→ P1-11/12/P2-22 CI 前端覆盖率门禁+Trivy 前端+clean → P1-13/P3-28 JWT iss/aud/jti+token 撤销+DEV_SECRET 隔离 → P1-14 本地 DB 端口 5433→5432 对齐 → P1-15 logback 全局日志脱敏 → P2-18 jacoco 排除 entity 充数+门禁口径 → P2-20 ConversationServiceImpl 占位参数处置+staging 死配置删除 → P2-24/P3-31 tts requirements 上限+Python Dockerfile 加固 → P0-6 ONNX 模型获取脚本+冒烟校验 → P0-4/P1-9 cd.yml rsync 前端+CD 回滚机制 → P2-17/23/26/27/P3-30 文档同步（design/14 保留期 30→180 天、design/12 前端 TS 修正、design/16 审计日志/系统配置 🟩、design/33 保留策略对齐）→ P1-7/P3-29 冻结目录核对（frozen/ 8 份设计文档任务已全部登记于 §二十/§二十一/§二十三 + DESIGN-OVERVIEW v4.0，无需补）。全部经独立验证（后端 mvn 测试 + 前端 tsc/build/vitest + YAML/compose 校验）。

> 说明：§二十三 P0/P1/P2 backlog 中大量 ✅ 实为态③「已编码未接线」孤儿，**逐行裁决归口 fix-12**（与项目负责人逐项确认），本节仅先校正最高信号的失实条目，不在此重复逐行改标。

**fix-12 裁决结果（2026-07-28，项目负责人确认）：**
> 全量扫描（从 18 Controller + @Scheduled + Spring 自动装配出发追踪依赖链）实测 **39 个孤儿**（审计时 43 个含世界 B 已删组件）。
> - **删除 3 个**（YAGNI，零消费者基础设施）：`CacheService` + `CacheServiceTest` / `BusinessMetrics` / `PageResponse`
> - **~~保留·待接线 27 个~~** ✅ 全部接线完成（2026-07-28 P0+P1 批次）：ORCH/CBT/MEM/EMP/ALLY/WB/PEVAL/TOOL/TTSFX/AB/BILL/RISK-204/SAFE-204 全系列生产可达
> - **保留·远期 5 个** ✅ 已接线（2026-07-28）：SessionEndAnalyticsService 聚合调用（VoiceEmotionTrendAnalyzer/TrendAnomalySignaler/EmotionOrchestrationEvaluator/ProfileEffectivenessTracker）+ endSession 链
> - **保留·暂缓 3 个**：AssessmentScoringEngine / ScoringResult / BuiltinScales（量表施测暂缓，决策 #21）
> - **~~保留·待接线（数据层）2 个~~** ✅ 已接线（2026-07-28，AiChatServiceImpl 审计落库）
>
> 审计修复批次 fix-01~12 **全部收官**。P0+P1 接线批次 **全部收官**（2026-07-28）。剩余待实施项均为 🔭 远期或暂缓。

---

## 一、文档整合任务（当前阶段）

| 任务ID | 任务描述 | 状态 | 负责人 | 开始日期 | 完成日期 | 备注 |
|--------|----------|------|--------|----------|----------|------|
| DOC-001 | 提取 15 份 docx 内容为 txt | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | textutil 转换 |
| DOC-002 | 创建 design/ 与 doc/ 目录结构 | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 初版为 design/docs+design/his，后纠偏为 design/+doc/（见 DOC-024） |
| DOC-003 | 将原始 docx 归档至 doc/ | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | git mv 保留历史（中途从 design/his 迁至 doc） |
| DOC-004 | 创建 DESIGN-OVERVIEW.md 总览 | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 含目录、关键摘要 |
| DOC-005 | 创建 TASK-TRACKER.md 跟踪表 | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | |
| DOC-006 | 转换 01_产品架构图 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 338 行，关键内容已转换 |
| DOC-007 | 转换 02_Prompt体系设计 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 含安全 Advisor 链顺序 |
| DOC-008 | 转换 03_CBT对话流程树 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | |
| DOC-009 | 转换 04_风险识别规则库 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | risk_event 为实现基准 |
| DOC-010 | 转换 05_老师后台设计 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | S0-S3 映射红橙黄绿 |
| DOC-011 | 转换 06_数据库结构设计 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 622 行，DDL 核心 |
| DOC-012 | 转换 07_SaaS多学校隔离 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | Schema 级隔离 fail-fast |
| DOC-013 | 转换 08_MVP最小可行版本 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 431 行，完整转换 |
| DOC-014 | 转换 09_商业模式与采购 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 参考类 |
| DOC-015 | 转换 10_政策与合规风险 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 含合规硬约束映射 |
| DOC-016 | 转换 11_竞品深度分析 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 参考类 |
| DOC-017 | 转换 12_技术架构图 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 重大改写：微服务→模块化单体 |
| DOC-018 | 转换 13_Agent工作流 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | LangGraph→Spring AI 改写 |
| DOC-019 | 转换 14_儿童安全对话规范 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 危机热线固化铁律 |
| DOC-020 | 转换 15_心理知识库建设 为 md | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | RAG/Spring AI 适配 |
| DOC-021 | 更新 STRUCTURE.md 反映 docs/his 结构 | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | §2.2 拆分约定 |
| DOC-022 | 更新 BEACON.md/OVERVIEW 引用新结构 | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 修正 6 处断链接 |
| DOC-023 | Git commit 文档整合变更 | ✅ 完成 | Agent | 2026-07-23 | 2026-07-28 | 已在 0860320 提交，工作区干净 |
| DOC-024 | 目录结构纠偏：md 拍平至 design/、docx 迁至 doc/ | ✅ 完成 | Agent | 2026-07-23 | 2026-07-23 | 对齐项目负责人原意，STRUCTURE/BEACON/OVERVIEW 同步 |
| DOC-025 | **设计文档整体规整**：58 份旧文档按使用场景合并为 12 份（01 概述/02 数据库/03 架构/04 部署/05 测试/06 配置与外部服务/07 商业化合规/08 概要/09 学生端上卷/10 学生端下卷/11 老师端/12 家长端）；旧文档（50 份）归档 design/his/；frozen/（34/38-43/58）不合并待后续开发时整合；DESIGN-OVERVIEW v5.0 重写（含编号对照表）；BEACON/STRUCTURE/TASK-TRACKER 引用同步 | ✅ 完成 | Agent | 2026-07-28 | 2026-07-28 | 用户指令：合并分类/最终设计方法输出/旧文档归档/冻结文档不动；编号对照见 DESIGN-OVERVIEW §二 |
| DOC-026 | doc/ 根目录全量归档：15 份原始 docx + README.md 移入 doc/his/（git mv，doc/ 仅存 his/），废弃作历史材料；design/his/ 15 份 md 来源标注 doc/→doc/his/；BEACON/DESIGN-OVERVIEW/README/STRUCTURE 引用同步 | ✅ 完成 | Agent | 2026-07-29 | 2026-07-29 | 用户指令：doc 下的文档全部归档到 /his，废弃，作为历史材料；COMP-010 报告保留原路径引用（历史快照） |
| DOC-052 | **设计文档全面更新**：12 份合并文档同步 2026-08-05 三个提交——bd9d215 fix-13 收官（16 项：限流 P0-2/V32 P0-3·P1-8·P2-16/ONNX P0-6/监控 P1-10/CI 门禁 P1-11·12/日志脱敏 P1-15/JWT+撤销 P1-13·P3-28/端口 P1-14/rsync+回滚 P0-4·P1-9）、e173df7 CD 门禁、62bb542 P1 前端 4 项（CSP wasm/FE-2 大屏字段对齐/FE-3 导出当前会话/FE-4 WS 握手 subprotocol 鉴权）。逐份落点：04 部署（CD 回滚/rsync/压测/本地端口/运维）、05 测试（1466 用例/84.3%/门禁口径/SIT）、09 上卷（日志 PII 脱敏/JWT 四要素+撤销/限流防爆破/归口统计）、10 下卷（TTS v3-flash/方言修正/ONNX 脚本）、11 老师端（WS 握手鉴权/QualityPanel/BigScreen/FE 四项）、02 数据库（V32 修正：content_summary 扩 TEXT+僵尸 _enc 列删除）、08 概要（WS 协议/认证安全）、06 配置（ASR 默认 funasr/language_mode 废弃/M5）、01 概述（M5 先行落地注记）、07 合规（日志脱敏双保险）、12 家长端（tokenType=parent_report）；03 架构核对无滞后。数字验证：05 §8.1（1466/84.3%/713）、10 §8.2（43/1/1/8/3=56）、11 §14（12/1/13=26）全部一致 | ✅ 完成 | Agent | 2026-08-05 | 2026-08-05 | 用户指令：结合当前代码的实际实现，根据近期开发的提交情况，全面更新设计文档，将设计文档内容进行细化、补充完善 |
| DOC-053 | **设计文档 2026-08-02 同步**（补充完善）：针对 2026-07-31 至 2026-08-02 期间 60+ 提交中未纳入 DOC-052 的六大变更深挖补充。落点：① BEACON.md：头追加 2026-08-02 同步说明（10 大类变更）；决策表新增 #22-27（CTX-Agent、声纹双模式、TTS 7×8、唤醒深化、模型自托管、WASM/SIMD/SAB）；当前状态补 32 个 DB 迁移/CTX-Agent 上线；设计演进日志 2026-08-02 行；② design/09 §八·五 新增「主 Agent 上下文简报（CTX-Agent，commit c9121a8 落地）」完整章节 193 行（动机/架构/4段式/落地代码/验收/任务归口 CTX-001~007）；§8.14 任务表新增 CTX-001~005 行；③ design/06：版本头追加同步；§3.3 声纹双模式（commit e6f86ab+0320d84）补 wespeaker 模型+两模式详解+SQL 隔离；§5.1 ASR/SER 解耦补并行执行/超时分层/metrics/合规；§6 拆为 §6.1/6.2/6.3（6.2 ONNX 自托管 + WASM/SIMD/SAB 兼容性表）；④ design/10 §7.6 唤醒深化（commit 689d6dd+4152297+8144101）补状态机加固+continuous+防抖+预加载策略+WASM/SIMD/SAB；⑤ design/03 升至 v3.1：§1 总体架构加端侧 AI 层；§4.1 补 CTX-Agent 4段式注入；§4.4 语音能力拆 Python 边车 + 端侧 WASM 自托管；§11.1 加 MINDSAFE_VOICEPRINT_MODE；⑥ design/04 升至 v3.1：§7.3 加 WASM/SIMD/SAB nginx COOP/COEP 配置；新增 §13 voice-service 部署深化（内存选型/模型宿主机缓存/BuildKit pip 加速）。**核对无滞后模块**：design/01/02/05/07/08/11/12 已含 2026-08-02 之前实现，无需重复 | ✅ 完成 | Agent | 2026-08-02 | 2026-08-02 | 用户指令：以 2026-07-31 以来的提交，核对当前代码实现，深度分析后，以当前最新的实现补充完善设计文档 |
| DOC-054 | **独立 agent 深度审计 + 设计文档补充完善（2026-07-31~08-01 约 55 个提交，剔除 docs/merge）**：起独立审计 agent 按五维度核查（架构合理性/代码质量/工程化规范/团队协作友好度/代码逻辑虚化度），评分 **6.5/10**（代码 8/10、文档一致性 5/10，属「实现好于文档」），产出 S1-S11 文档建议 + 问题清单（A1-A4 架构/C1-C4 代码质量/E1-E5 工程规范/O1-O5 过度设计/D1-D4 僵死代码），全部经代码 grep + 文档 grep 交叉验证。12 个核心提交：2678de6（P0+P1 接线收官：PiiDesensitizer 百家姓+地址 SAFE-204/TenantContextHolder runAsSystem/MindSafeTenantLineHandler fail-fast/GuardianConsentFlowIT 6 用例/RISK-204 attention 信号）、6630be3（ASR 双引擎 funasr/dashscope）、9340c6b（prepare-funasr.sh 宿主机缓存+entrypoint fail-fast）、adf7143（TTS DashScope WebSocket 流式）、7df53ef（声纹按钮显式触发+voice_credential 90 天）、c9121a8（ConversationContextAgent 344 行纯字符串组装，四要素注入 System Prompt Layer 3）、9200b83（extractPersonalInfo → SessionState.personalInfo 会话级）、4edb002（3 处 @Transactional+JDK25 兼容）、e6f86ab（声纹双模式 local/remote V27）、3a58654（占位符昵称 9 词+EmotionDiary/RelaxationExercises 重构）、461faf4（前端 552 tests）。逐份落点：09 上卷（RISK-204/SAFE-204 全量 ⬜→🟩 共 7 处/CTX-Agent §3.12.1 新章节（四要素表+双入口接线+余量质疑登记）/脱敏描述更新/P1 例外注记/统计 31=23🟩+3🟫+3⬜+1❌+1 决策）、10 下卷（中期记忆滚动更新生命周期/7.6.2 占位符昵称过滤）、06 配置（yaml 缩进修正/§5.2.1 模型部署与降级：MODEL_CACHE_DIR+manifest 比对+fail-fast 不静默上云）、04 部署（运维 7 语音模型缓存/16 TTS 流式，1-16 编号修复）。**✅ P1 已决策（2026-08-13 项目负责人拍板）**：CTX-Agent `extractPersonalInfo`（9200b83）用原文（非脱敏 safeContent）提取 realName/age/grade/class 问题——**决策结论：提取改喂脱敏文本 safeContent（1 行），保留“告诉过名字”开关语义（脱敏后“某人”仍触发分支），年龄/年级/班级提取保留（年龄适配核心）；实施待排期，本轮不改代码**。事实修正：注记原文“经身份简报明文注入 System Prompt（让 AI 用真名称呼）”与代码不符——D-8（2026-07-28）已实现注入侧昵称置换（真名不注入 LLM，ConversationContextAgentTest 有断言），实际剩余差异仅提取侧用原文（会话级 Redis，不持久化）。已确认无滞后（agent 验证）：声纹双模式/90 天/按钮触发（01 §3.7、08 §3.1、06 §3.3）、ASR 双引擎（06 §5）、TTS 三级降级（06 §4.5、10 §6.8）、7 音色/唤醒词「你好波波」（10 §7.6.1）。审计问题清单（A1-A4/C1-C4/E1-E5/O1-O5/D1-D4）建议后续按优先级处理，其中 D 类僵死代码需清理 | ✅ 完成 | Agent | 2026-08-05 | 2026-08-05 | 用户指令：起独立的 agent 对本项目进行全面深度审计（以生产可用为目标、悲观评分、按五维度核查），并以 2026-07-31~08-01 提交核对当前代码实现后补充完善设计文档；修改未提交，待用户确认 commit |
| DOC-055 | **DOC-054 审计问题清单 A/C/D/E 修复闭环（全 TDD，全量回归 1474 用例全绿）**：**A 架构 4 项**——A1 TenantContextHolder 线程传播边界（异步传播收口，边界测试）、A2 risk 评分双写冗余消除（RiskEvent 结构化评分落库 V33 + 评分器单写）、A3 会话状态膨胀收敛（SessionState 拆薄 + SessionStateTest）、A4 前端状态管理分散收敛（student-h5 useWakeEnabled hook 抽取 + 测试）；**C 代码质量 4 项**——C1 N+1 残留批量收口（HybridRetrievalService/MemoryRelevanceScorer 批量查询 + 测试）、C2 魔法值常量化（8 实体状态常量 + EntityStatusConstantsTest + 全量替换）、C3 Controller 过厚瘦身（TeacherQualityService 抽取 + TeacherQualityControllerTest/ServiceTest 全绿）、C4 异常吞没（损坏声纹留痕 WARN + 契约测试）；**D 僵死代码 4 项逐项裁决**（D1-D3 已清除/接线，D4 裁决后处理，全量回归确认无引用残留）；**E 工程规范 5 项**——E1 gen-changelog.sh（15 测试 + 初始 CHANGELOG）、E2 db-rollback-drill.sh 迁移回滚演练（14 测试 + V28~V33 rollback SQL 补齐）、E3 verify-doc-numbers.sh 文档数字防漂移（6 测试 + 首次校准）、E4 e2e smoke 断言 28→31、E5 check-commit.sh + .gitmessage 提交粒度规范（10 测试）。回归汇总：后端 711 + student-h5 661 + teacher-web 34 + parent-h5 23 + scripts 45 = **1474 用例全绿**（A/C/D 全量 mvn+vitest，E 四套 scripts 测试） | ✅ 完成 | Agent | 2026-08-05 | 2026-08-05 | 用户指令：A、C、D、E 按这个顺序逐个修复，以 TDD 方式开发；修改未提交，待用户确认 commit |
| DOC-056 | **设计文档一致性全面核对（2026-08-02 以来 47 个提交，编号消歧：原 DOC-053 与 2026-08-02 同步任务同号，main 合并后改此号）**：交叉核对 6 个代码批次与 12 份合并文档——612ef65（P1 后端 7 项：markAsRead IDOR/transitionCase 400+持久化/exportAlerts 数据范围/保留期 30→180/aliyun fail-closed/评分器 8 因子/consent 撤回）、8983862（审计二轮：验证码防爆破/N+1 批量/@Transactional/加密落库/ci.yml/从库读数）、88a8a7b（深度审计：SOS/GuardianConsentGate/RRF/GROUP BY/prepare-models）、890c72f（F-1~F-3/G-1/G-2：BoBoPet 8 态/工具箱/转派静音/模板矩阵/编辑工作流）、d30bc00（SEC-001~007/线程池/nginx 安全头/镜像名）、08-02 声纹 TTS 部署（v3-flash/阈值 0.55/service-manager.sh/PWA 禁缓存/V29/CFG）。逐份落点：09 上卷（RISK-203 6 处 ⬜→🟫+落地记录/RISK-202 线程池③+fail-fast/G-1 门禁硬化/SEC-001 新增/统计 31=21+3+5+1+1）、10 下卷（BoBoPet 🟫→🟩 两处：663 落地记录+927 归口表）、11 老师端（13.2 表追加 P1 修复+性能可靠性两行）、08 概要（GuardianConsentGate 组件名/SMS fail-closed/验证码防爆破/SEC-004/SEC-007）、04 部署（运维 13 service-manager+14 PWA 禁缓存/镜像名统一）、06 配置（数据保留期 normal-session-days=180）。已核对无滞后：09 G-1/G-2/KB-103/RRF/SOS/红队、06 CFG-001~008/声纹阈值/TTS、02 保留期 180、12 撤回/SEC-005/006、04 prepare-models/nginx/actuator/CORS。数字验证：09 任务归口 31=21🟩+3🟫+5⬜+1❌+1 决策 一致 | ✅ 完成 | Agent | 2026-08-05 | 2026-08-05 | 用户指令：以 2026-08-02 以来提交的变更，全面核对代码实现和设计文档一致性，补充和完善设计文档；main 合并后编号消歧 DOC-053→DOC-056；修改未提交，待用户确认 commit |

---

## 二、待确认决策（需项目负责人拍板）

| 决策ID | 决策描述 | 选项 | 推荐 | 状态 | 截止日期 |
|--------|----------|------|------|------|----------|
| DEC-001 | MVP 范围最终确认 | 以 design/08 为准 / 调整 | 以 design/08 为准 | ✅ 已确认 | 2026-07-23 |
| DEC-002 | Java 构建工具 | Maven / Gradle | Maven（信创/银行通用） | ✅ 已确认 | 2026-07-23 |
| DEC-003 | Java ORM 框架 | MyBatis-Plus / Spring Data JPA | MyBatis-Plus（政企/信创主流） | ✅ 已确认 | 2026-07-23 |
| DEC-004 | 3 版建设方案主版本 | 时间戳后缀版 / 整合版 | 需人工比对 md5 | ⛔ 作废（2026-08-05 项目负责人指示：三版差异已由 design/*.md 吸收消化，doc/his/ 只读归档，主版本确认无业务意义，不再决策） | 随时 |
| DEC-005 | 首个 LLM Provider | DeepSeek / 通义 / GLM | DeepSeek（性价比高） | ✅ 已确认（deepseek-v4-flash/pro） | 2026-07-23 |
| DEC-006 | 信创数据库选型 | 达梦 / 人大金仓 / 其他 | MVP 用 PG，M3+ 评估 | 🔒 冻结（随 frozen/41 信创专题跟踪，M3+/政企信创触发时解冻议决） | M3 前 |
| DEC-007 | **后台管理端 AdminConsole 议决（doing/83，2026-08-09）**：① R-1 平台账号模型=**独立 platform_admin 表 + 独立登录端点**（方案 A）② R-2 服务操作执行通道=**P0 只读展示 + SSH 人工**（方案①，后端执行通道挂远期）③ R-7 运维角色边界=**ops_admin 仅看聚合数据，学生级明细仅 super_admin/audit** ④ R-8 登录体系=**独立登录端点 + 独立 token 前缀 PLATFORM_** ⑤ M4 计量采集层（usage_events）**先行落地**（属计量非计费，脱离 frozen/38 同步登记）⑥ R-3/R-4 留待 P1/P3 阶段确认；R-6/R-9~R-12 照设计执行 | 按分析建议拍板（用户指令：按建议执行落地，后续逐步推进） | ✅ 已确认 | 2026-08-09 |

---

## 三、MVP 开发任务（M1，已完成）

> 注：M1 全部任务已在 Phase 1-10 中完成，含 Maven 多模块、多租户、AI 对话、风险识别、双前端、Docker 部署。

| 任务ID | 任务描述 | 模块 | 状态 |
|--------|----------|------|------|
| M1-001 | Maven 多模块骨架搭建（7 模块） | backend/ | ✅ 完成 |
| M1-002 | PostgreSQL 初始化 + Flyway 迁移 | backend/ | ✅ 完成 |
| M1-003 | Schema 级多租户路由实现 | counseling-tenant/ | 🟧 部分实现（名不副实已校正）——fix-06 落地**行级**隔离纵深防线：`TenantLineInnerInterceptor` + `TenantContextHolder` + `ParentAuthService` 去硬编码；2026-07-28 M1-003 fail-fast 已收紧：无上下文且非系统作用域的业务表 DAO 调用抛 `IllegalStateException`，合法跨租户链路（8 处）经 `runAsSystem`/`callAsSystem` 显式声明 + `TaskDecorator` 异步传播，单测+IT 全绿；**仍为共享 tenant_template schema 行级隔离，非 Schema 级物理隔离**（路线 A 已定稿，B 挂起），见审计 P-02/P-06 + design/07 §11 |
| M1-004 | 用户与权限模型（JWT + RBAC） | counseling-domain/ | ✅ 完成 |
| M1-005 | Spring AI LLM Provider 接入（DeepSeek） | counseling-ai/ | ✅ 完成 |
| M1-006 | Safety Agent 实现（双层输出审查 + PII） | counseling-ai/ | ✅ 完成 |
| M1-007 | Emotion Agent + CBT Agent 实现 | counseling-ai/ | ✅ 完成 |
| M1-008 | 风险关键词识别规则库（10 类信号） | counseling-ai/ | ✅ 完成 |
| M1-009 | 对话 API（学生端 SSE 流式） | counseling-api/ | ✅ 完成 |
| M1-010 | 预警通知服务（WebSocket 实时推送） | counseling-service/ | ✅ 完成 |
| M1-011 | 学生端 H5（React 19 + Tailwind + PWA） | frontend/student-h5/ | ✅ 完成 |
| M1-012 | 教师端 Web（React 19 + Ant Design 6） | frontend/teacher-web/ | ✅ 完成 |
| M1-013 | Docker Compose 部署配置 | deploy/ | ✅ 完成 |
| M1-014 | 单元测试（123 个，JUnit 5） | 各模块 src/test/ | ✅ 完成 |

---

## 四、M2 任务（已完成，在 Phase 11-15 中实现）

| 任务ID | 任务描述 | 状态 |
|--------|----------|------|
| M2-001 | 放松呼吸练习（学生端 CSS 动画） | ✅ 完成 |
| M2-002 | 高风险学生列表（教师端） | ✅ 完成 |
| M2-003 | 学生档案查看 + AI 摘要（教师端） | ✅ 完成 |
| M2-004 | 使用量/预警量统计（教师端图表） | ✅ 完成 |
| M2-005 | 满意度评价功能（学生端 + 教师端统计） | ✅ 完成 |
| M2-006 | 会话转人工（红色风险 → 教师接管） | ✅ 完成 |
| M2-007 | 家长端 H5 报告（JWT 链接访问） | ✅ 完成 |
| M2-008 | 周报导出（可打印 HTML） | ✅ 完成 |

---

## 五、商业化版本开发（Phase 1-20，已完成）

| Phase | 核心功能 | 状态 |
|-------|----------|------|
| 1-3 | 后端骨架 + 多租户 + AI 对话 + 风险识别 + 学生端 H5 | ✅ |
| 4-6 | 教师端工作台 + 预警队列 + WebSocket 实时通知 | ✅ |
| 7-8 | 语音输入/TTS + 会话历史 + 设置面板 | ✅ |
| 9-10 | 告知同意 + 试用注册 + 密码管理 | ✅ |
| 11-12 | PWA 离线 + CSV 导出 + Prometheus 监控 + 批量导入 | ✅ |
| 13-14 | 情绪趋势分析 + 班级统计 + 学生备注 | ✅ |
| 15 | 会话转人工 + 家长 H5 + 周报导出 | ✅ |
| 16 | 满意度分析 + 呼吸练习增强 + 移动端适配 | ✅ |
| 17 | 平台管理后台 + 质量监控 + 情绪日记 | ✅ |
| 18 | 企微 OAuth + 数据大屏 + 会话导出 PDF | ✅ |
| 19 | Docker Compose + 新手引导 + 话术模板 + 成就系统 | ✅ |
| 20 | .env.example + 暗色模式 + 学生端引导动画 | ✅ |

---

## 六、风险与问题跟踪

| 问题ID | 问题描述 | 影响 | 状态 | 责任人 | 解决方案 |
|--------|----------|------|------|--------|----------|
| RISK-001 | 15 份 docx 内容量大，md 转换耗时 | 文档整合进度 | ✅ 已解决 | Agent | 分批转换完毕，15/15 均已落 md |
| RISK-002 | 12 号技术架构图过度设计（微服务） | 技术选型理解 | ✅ 已解决 | - | 已裁决：模块化单体，12 号§10 保留对照 |
| RISK-003 | 13 号 Agent 工作流基于 LangGraph | Java 技术栈适配 | ✅ 已解决 | Agent | 已改写为 Spring AI（决策 #9） |
| RISK-004 | pgvector 在信创环境不可用 | 长远私有化部署 | 🔒 冻结（frozen/41 信创专题，M3+/政企信创触发时解冻评估） | 项目负责人 | 国产向量方案评估随 frozen/41 跟踪（原 🟡 中，2026-08-05） |
| RISK-005 | 3 版建设方案内容有差异 | 需求理解一致性 | ✅ 关闭（2026-08-05：三版内容已全部演进吸收至 design/*.md，主版本不再确认，DEC-004 作废） | 项目负责人 | 原：需人工比对 md5 后确定主版本；随 DEC-004 作废一并关闭 |
| RISK-006 | 首次目录层级理解偏差（多套一层 docs/his） | 文档导航/引用一致性 | ✅ 已解决 | Agent | 2026-07-23 纠偏为 design/+doc/，同步 5 份状态文件 |

---

## 七、里程碑计划

| 里程碑 | 目标 | 计划日期 | 实际日期 | 状态 |
|--------|------|----------|----------|------|
| **M0：文档整合完成** | 15 份 docx 转为 md，总览/跟踪表就绪 | 2026-07-23 | 2026-07-23 | ✅ 完成 |
| **M0.5：决策确认 + 开发规范** | MVP 范围、Java 子选型确认；开发规范制定 | 2026-07-23 | 2026-07-23 | ✅ 完成 |
| **M1：核心对话+风险识别** | 最小闭环验证 | 2026-09-23 | 2026-07-23 | ✅ 完成（Phase 1-10） |
| **M2：功能体验完善** | 放松训练+教师后台+家长端 | 2026-11-23 | 2026-07-23 | ✅ 完成（Phase 11-15） |
| **M3：商业化版本** | 企微/大屏/导出/成就/部署 | 2027-01-23 | 2026-07-23 | ✅ 完成（Phase 16-20） |
| **M4：部署上线** | 云资源采购 + 生产部署 + 真实用户试用 | 待定 | - | 🔒 冻结跟踪（2026-08-05，依赖 frozen/60/61 解冻后启动）；2026-11-03/04 生产环境已主动下线清理（2026-12-01 核实，见 design/04 §5.4 / DEPLOY-GUIDE Step 6） |

---

## 八、内容安全审查体系（M1 已实现，2026-07-23 提交 commit 9ec5278）

| 任务ID | 任务描述 | 模块 | 状态 | 备注 |
|--------|----------|------|------|------|
| SAF-001 | 输入侧风险识别（10 类信号关键词硬规则） | counseling-ai/risk/ | ✅ 完成 | `RiskDetectorServiceImpl` |
| SAF-002 | 输入侧 PII 服务端脱敏（手机/身份证/邮箱） | counseling-ai/safety/ | ✅ 完成 | `PiiDesensitizer` |
| SAF-003 | 输出 Layer1 流式关键词硬过滤（滑动窗口） | counseling-ai/safety/ | ✅ 完成 | `OutputContentFilter` + `SafetyKeywordLibrary` |
| SAF-004 | 输出 Layer2 异步 SAF-002 语义审查 | counseling-ai/safety/ | ✅ 完成 | `OutputReviewService`（fire-and-forget） |
| SAF-005 | 违规上报（依赖倒置，写 risk_events + 通知） | counseling-service/safety/ | ✅ 完成 | `OutputSafetyReporter` 端口 + `OutputSafetyReporterImpl` 适配器 |
| SAF-006 | 单元测试（5 个测试类） | 各模块 src/test/ | ✅ 完成 | 见 design/04 §17.6 |

---

## 九、设计文档维护与试用准入（2026-07-23）

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| DOC-025 | 新增 design/21 认证与试用准入设计（兼容认证+告知同意） | ✅ 完成 | 4 个决策点（D1-D4）待项目负责人拍板 |
| DOC-026 | 同步内容安全审查到 design/04 §十七（已实现，真实类名） | ✅ 完成 | 输入风险/PII/输出双层/上报/测试 |
| DOC-027 | 对齐 design/14 §11 实际类名（目标设计 vs M1 实现） | ✅ 完成 | 补输出审查/PII 行 |
| DOC-028 | 对齐 design/18 §3 SAF-002 + §13 Advisor 链实现状态 | ✅ 完成 | 实际占位符 {candidate_reply}/{context} |
| DOC-029 | 立"设计文档与代码一致"底线规则 | ✅ 完成 | core-red-lines §4.5 / AGENTS §3.5 / design-persistence §4.2 |
| DOC-030 | 更新 BEACON / DESIGN-OVERVIEW / TASK-TRACKER | ✅ 完成 | 决策 #10-12、导航 21、版本 v1.5 |
| AUTH-001 | 实施试用准入 P0（告知同意门控+试用注册+ChatController 接 SecurityContext） | ✅ 完成 | Phase 9-10 实现 |
| AUTH-002 | chat 端点收紧鉴权 + 前端接入 JWT | ✅ 完成 | Phase 9-10 实现 |
| AUTH-003 | consent_records / trial_invite_codes 表迁移脚本 | ✅ 完成 | V6__trial_access.sql |

---

## 十、学生心理画像（design/23 + design/29）

### 基础画像（已完成）

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| PROF-001 | P0：student_profiles 表 + 情绪基线 + 风险轨迹（SQL 聚合） | ✅ 完成 | V12 迁移 + StudentProfileService |
| PROF-002 | P0：对话时注入画像到 System Prompt | ✅ 完成 | AiChatServiceImpl 3.6 段 |
| PROF-003 | P1：沟通偏好 + 技巧有效性（LLM 提炼） | ✅ 完成 | ProfileExtractorService 异步提炼 + Prompt 注入增强 |
| PROF-004 | P2：成长轨迹 + 里程碑 + 教师端雷达图 | ✅ 完成 | ProfileRadarService + ECharts 雷达图 + 里程碑检测 |

### 年龄适配与画像增强（design/29，P0/P1 已实施）

> 核心问题：grade_level 硬编码 "5-6"、语言模板从未调用、User.gradeCode 未传入 AI 层、画像无年龄/性格维度。
> 核对结论（2026-07-27）：P0+P1（PROF-010~015 + PROF-019）已实现，与 [BEACON.md](BEACON.md) L63 一致；P2/P3 保持待开始/远期。

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| PROF-010 | P0：接通年级——SessionState 新增 grade + AiChatService 接口新增 grade 参数 + gradeCode 解析 | ✅ 完成 | `User.gradeCode` 字段 + `AiChatService.chat` 接 grade 参数 + `ConversationServiceImpl.parseGradeCode`，design/29 §3.1-3.3 |
| PROF-011 | P0：调用 languageTemplateForGrade(grade) 加载语言模板追加到 System Prompt | ✅ 完成 | `PromptTemplateService.languageTemplateForGrade` + `AiChatServiceImpl` L70/L128 调用，design/29 §3.4 |
| PROF-012 | P0：buildProfilePrompt 追加「基础属性」段（年级/年龄/性别/表达深度） | ✅ 完成 | `StudentProfileService.buildProfilePrompt` 含 `## 基础属性` 段，design/29 §3.5 |
| PROF-013 | P1：语言模板升级（三维度：认知水平+比喻库+互动模式+CBT 深度） | ✅ 完成 | LANG_001/002/003 已重写为五段（认知水平/语言约束/比喻库/互动模式/禁止），design/29 §3.9 |
| PROF-014 | P1：性别 × 年龄交叉策略（buildGenderStyle 按年级段分化） | ✅ 完成 | `AiChatServiceImpl.buildGenderStyle` 6 分支矩阵（男/女 × low/mid/high），design/29 §3.10 |
| PROF-015 | P1：动态降级机制（expressionDepth < 0.3 → 降低语言复杂度） | ✅ 完成 | `ConversationServiceImpl.computeEffectiveGrade`，风险场景不降级，design/29 §3.11 |
| PROF-016 | P2：V18 迁移 student_profiles 新增 personality_traits JSONB 列 | ✅ 完成 | V18 迁移 + StudentProfile 实体扩展，design/29 §4.2 |
| PROF-017 | P2：LLM 提炼扩展（PROFILE_EXTRACTOR 新增性格维度：内向/敏感/好奇/兴趣） | ✅ 完成 | ProfileExtractorService.mergePersonalityTraits + EMA 合并，design/29 §3.6 |
| PROF-018 | P2：性格 → Prompt 策略映射 + dominant_interests 暖场取材 | ✅ 完成 | StudentProfileService.appendPersonalityStrategy，design/29 §3.8 |
| PROF-019 | P0-P1 集成测试（1 年级 vs 6 年级 System Prompt 差异 + 降级 + 风险不降级回归） | ✅ 完成 | `ConversationServiceImplTest.GradeComputation` 6 用例（含风险不降级回归），design/29 §七 |
| PROF-020 | P3：画像效果量化（A/B 适配 vs 不适配的满意度/会话深度对比） | 🔒 冻结（frozen/39 效果量化与 A/B 实验专题，2026-08-05） | design/39（工程化设计），design/29 §八 |
| PROF-022 | 初高中学段适配缺口评估（话术/量表/UI 全维度，K12 口径定稿配套挂账，09 §10.1/11 §9.3；PROF-021 已被 design/44 占用故跳号） | 🔒 冻结（2026-08-05 纳入冻结规划；初高中版本启动时解冻） | 2026-07-28 项目负责人定稿维持 K12 表述的风险缓释项 |

---

## 十一、身份认证优化（design/24）

### 阶段一：M1 试用加固（近期开发）

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| AUTH-010 | 邀请码一人一码（教师批量生成 + 用后作废） | ✅ 完成 | P0，V13 迁移 + AdminController 批量生成 |
| AUTH-011 | 学生 PIN 码（4-6位数字 + BCrypt） | ✅ 完成 | P0，set-pin/pin-login 端点 |
| AUTH-012 | 登录失败锁定（Redis 计数器 5次/15min） | ✅ 完成 | P0，LoginLockoutService |
| AUTH-013 | 家长 Token 绑定手机 + 短信验证 | ✅ 完成 | P1，SmsService + PhoneVerificationService + ParentController 端点 |
| AUTH-014 | 密码策略（8位+复杂度 + 90天过期） | ✅ 完成 | P1，PasswordPolicyService + V14 迁移 |

### 阶段二：M2 学校正式部署（后续待办）

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| AUTH-020 | 学校 Excel 批量导入学生名单 | ✅ 完成 | CSV 导入（AdminController + AdminPanel UI） |
| AUTH-021 | 企微/钉钉 OAuth 配置上线 | 🔒 冻结（同 BIZ-002，见 frozen/61） | 代码已就绪，需企业主体 + 配置 corpId/secret |
| AUTH-022 | 家长微信小程序 + 微信 OAuth 登录 | 🔒 冻结（frozen/43 家长端小程序化专题，企业主体认证门禁，2026-08-05） | design/43（Taro 迁移），见 PARENT-WX 系列任务 |
| AUTH-023 | 监护人同意闭环（短信确认链接）+ 对话入口门禁 | ✅ 完成（门禁 fix-04） | GuardianConsentService（发起/确认/hasGuardianConsent）+ AuthController 端点；ChatController.createSession/sendMessage/sendNudge 前置 `hasGuardianConsent` 校验，未同意抛 CONSENT_REQUIRED(20003)，endSession 不门禁。审计 R-03：此前仅有闭环无运行时门禁，学生可绕过同意直接对话，现已接线，ChatControllerTest 7 用例守卫 |

### 阶段三：合规加固（后续待办）

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| AUTH-030 | 使用时长限制（每日≤30min） | ✅ 完成 | 未保法，UsageTimeLimitService + Redis 每日累计 |
| AUTH-031 | 数据最小化审计 + 定期清理 | ✅ 完成 | DataRetentionCleanupJob + @EnableScheduling，普通30天/高风险365天 |
| AUTH-032 | 家长撤回同意 → 冻结+删除 | ✅ 完成 | PIPL §47，ConsentWithdrawalService + ParentController 端点 |
| AUTH-033 | 年度合规审计报送 | 🔒 冻结（同 COMP-007，见 frozen/60） | 未保条例 §37，流程性报送（非代码），上线后 1 年内 |
| AUTH-034 | WebAuthn 设备端指纹/Face ID（可选） | 🔒 冻结（同 COMP-008：2026-08-05 纳入冻结规划，真机测试条件触发，**远期再考虑**） | 不采集生物数据，需真机测试 |
| AUTH-040 | 监护人同意 SMS 闭环（替代试运行自动写入） | ✅ 代码侧完成（2026-07-31） | PIPL §31 完整闭环已落地：配置开关 `mindsafe.consent.trial-auto-grant`（默认 true=试运行自动写入；prod compose 默认 false）→ 注册响应 `guardianConsentPending` → 前端收集监护人手机号 + 验证码确认页（student-h5）→ `/guardian-consent/request+confirm` 写入 guardian_consent；age≥14 本人同意注册即写入（修复 14+ 被门禁卡死 bug）。测试：单测 7 用例 + GuardianConsentFlowIT 6 用例全绿。剩余前置：DEPLOY-010 阿里云 SMS 签名/模板（生产开启 `SMS_PROVIDER=aliyun`） |

---

## 十二、家长端 H5（design/26）

### P1：H5 移动网页（本期）

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| PARENT-001 | Vite+React 工程初始化 + 基础架构 | ✅ 完成 | frontend/parent-h5 |
| PARENT-002 | 手机验证页（send-code → verify-phone） | ✅ 完成 | |
| PARENT-003 | 情绪周报页（/parent/report） | ✅ 完成 | |
| PARENT-004 | 同意管理页（撤回同意 + 二次确认） | ✅ 完成 | |
| PARENT-005 | 构建验证 + nginx 部署配置 | ✅ 完成 | vite build 成功，base=/parent/ |
| TOC-GATE-001 | **toC 认证验证码回显上线门禁登记（裁决 8：门禁登记 + 标注，不改短信通道）** | ⚠️ 试点期演示行为登记（板块09 P1-1，2026-08-12 专题 H） | 演示行为：试点期 SMS=logging（冻结决策）下 send-toc-code 响应回显验证码（`TocSendCodeResult.code`，任意手机号可注册登录 → 档案 CRUD/隐私删除，属红线域演示认证）；前端类型已标 `@deprecated` + TODO[GATE-TOC-001] 门禁锚点（parent-h5/src/services/toc.ts）；**移除条件：接入短信通道（.env 设 SMS_PROVIDER=aliyun）即移除回显**——届时删除 code 字段与回显消费（toc-login setEchoCode）并改造 tocFlow.e2e.test.ts 为 mock 短信通道断言；后端 send-code 实现本次不动（裁决 8） |

### P2：微信小程序（远期规划，不丢失）

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| PARENT-WX-001 | 微信小程序工程注册 + AppID 配置 | 🔒 冻结（frozen/43） | design/43 W-1，需企业主体认证 |
| PARENT-WX-002 | wx.login → openid → parent_bindings 绑定 | 🔒 冻结（frozen/43） | design/43 §3.3/W-4，后端补绑定端点 |
| PARENT-WX-003 | 微信 OAuth 授权页（获取手机号） | 🔒 冻结（frozen/43） | design/43 §3.3，getPhoneNumber 需企业认证 |
| PARENT-WX-004 | taro build --type weapp + 真机调试 | 🔒 冻结（frozen/43） | design/43 W-5 |
| PARENT-WX-005 | 小程序提审 + 上线 | 🔒 冻结（frozen/43） | design/43 W-7，隐私协议/类目审核 |
| PARENT-WX-006 | 订阅消息推送（周报通知） | 🔒 冻结（frozen/43） | design/43 §3.4，微信订阅消息 API |

---

## 十三、商用部署就绪（M4 前置）

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| DEPLOY-001 | nginx /parent 路由修复（alias + SPA fallback） | ✅ 完成 | deploy/nginx/default.conf |
| DEPLOY-002 | docker-compose.prod.yml 挂载 parent-h5 + 路径对齐 | ✅ 完成 | /app/student, /app/teacher, /app/parent |
| DEPLOY-003 | deploy.sh 加入 parent-h5 构建+上传 | ✅ 完成 | |
| DEPLOY-004 | 环境变量修复（Redis密码/JWT/SMS/CORS） | ✅ 完成 | docker-compose.prod.yml + .env.example |
| DEPLOY-005 | SMS 可配置化（logging/aliyun 切换） | ✅ 完成 | AliyunSmsService + @ConditionalOnProperty |
| DEPLOY-006 | CORS + 安全头（X-Frame-Options/XSS） | ✅ 完成 | SecurityConfig 加固 |
| DEPLOY-007 | 学校初始化工具（init-school.sh） | ✅ 完成 | 租户+学校+管理员+邀请码 |
| DEPLOY-008 | pgcrypto 扩展（V15 迁移） | ✅ 完成 | crypt/gen_salt 依赖 |
| DEPLOY-009 | 生产部署执行 | ✅ | 三端上线 + nginx /parent 路由 |
| DEPLOY-010 | 阿里云 SMS 签名/模板申请 | 🔒 冻结（同 BIZ-003，见 frozen/61） | 需企业主体 + 审核（AUTH-040 生产态前置） |

---

## 十四、家庭码认证关联体系（FAM）

> 设计思路：教师是信任锚点。学生注册获得家庭码，家长用家庭码+手机号+密码绑定孩子。
> MVP 阶段无需短信，正式版加短信验证只需一步。

| 编号 | 任务 | 状态 | 备注 |
|------|------|------|------|
| FAM-001 | V16 迁移：users.family_code + parent_accounts + parent_student_links | ✅ | |
| FAM-002 | 学生注册时生成家庭码 + /me 返回 familyCode | ✅ | |
| FAM-003 | 家长注册 API（家庭码+手机号+密码+关系） | ✅ | |
| FAM-004 | 家长登录 API（手机号+密码） | ✅ | |
| FAM-005 | 家长端 H5 改造（家庭码注册页 + 密码登录） | ✅ | |
| FAM-006 | 学生端注册成功页显示家庭码 | ✅ | |
| FAM-007 | 家长查看周报改用正式 JWT（复用现有 /parent/report） | ✅ | |

---

## 十五、波波小精灵品牌与宠物交互（design/27）

> 设计思路：品牌固化（波波小精灵）+ 伙伴宠物化（四态动画）+ 语音输入圆球化（宠物与圆球合一），纯前端改动，后端零改动。

| 编号 | 任务 | 状态 | 备注 |
|------|------|------|------|
| BOBO-001 | 品牌固化：PWA 名/title 改「波波小精灵」+ 海豚 favicon/PWA 图标 + 三主题角色固定波波 | ✅ 完成 | index.html / vite.config.js / public/* / ThemeProvider.jsx |
| BOBO-002 | 波波 SVG 角色组件（BoBoPet.jsx，逐部件可动画 + 四态动画基础） | ✅ 完成 | 纯 SVG，随主题变色 |
| BOBO-003 | 圆球变形 + 触感反馈（按住蜷成发光圆球 + vibrate + iOS 视觉补偿） | ✅ 完成 | navigator.vibrate 降级策略 |
| BOBO-004 | 话语气泡组件（SpeechBubble.jsx）+ useTtsPlayer 暴露 currentSentenceText | ✅ 完成 | 逐句滚动与 TTS 同步 |
| BOBO-005 | 接入 ChatRoom（手机悬浮输入栏右上角 + Pad 左栏合并，删除旧麦克风按钮） | ✅ 完成 | 状态映射：recording/streaming/tts.playing；手机气泡右对齐防溢出 |
| BOBO-006 | WelcomeGuide 增加「按住波波说话」引导 + AI 人设改波波（design/18 + 后端 prompt）+ 构建验证 | ✅ 完成 | vite build 通过；后端问候语同步改波波（待部署生效） |

---

## 十六、语音唤醒与冷场引导（design/28）

> 设计思路：三个叠加式能力——唤醒词"哈喽波波"（Transformers.js + Whisper 本地引擎，监听严格限定在对话会话内）+ 冷场决策模型（多信号加权+画像关联，先判断该留白还是该暖场）+ 音色人设（中性角色+男女/温柔音色）；后端 nudge SSE 接口 + 前端沉默检测，不改动现有按住说话主路径。

| 编号 | 任务 | 状态 | 备注 |
|------|------|------|------|
| WAKE-001 | 设计文档 design/28 + design/18 登记 TSK-004 + OVERVIEW/TRACKER/BEACON 同步 | ✅ 完成 | 阶段 0 设计先行 |
| WAKE-002 | 问候语加昵称"哈喽，[昵称]！"（buildGreeting + user.pseudonym） | ✅ 完成 | 阶段 1 后端，唤醒词 onboarding |
| WAKE-003 | 冷场决策模型（信号 A-F 加权评分卡 + 硬规则覆盖）+ SessionState 字段（nudgeCount/lastNudgeAt/expressionDepth/最后消息类型）+ createSession 画像加载 | ✅ 完成 | 阶段 1 后端，信号 F=画像沟通偏好 |
| WAKE-004 | TSK-004 prompt 文件 proactive_nudge_zh-CN_v1.0.0.md + PromptTemplateService.TSK_004 常量 | ✅ 完成 | 阶段 1 后端 |
| WAKE-005 | AiChatService.chatProactive（不写伪造学生消息、nudge 指令追加 system 层、复用双层安全管线） | ✅ 完成 | 阶段 1 后端，不污染记忆 |
| WAKE-006 | ConversationService.sendNudgeStream + ChatController POST /nudge SSE 端点 + 护栏（2 次上限/间隔/escalated 拒绝） | ✅ 完成 | 阶段 1 后端 |
| WAKE-007 | tts-service 补 xiaotaiyang 人设（zh-CN-YunxiNeural）+ CosyVoice2 persona→speaker 映射（去硬编码"中文女"） | ✅ 完成 | 阶段 1 后端，功能三缺陷修复 |
| WAKE-008 | 后端单元/集成测试（问候含昵称、决策模型用例含画像信号 F、护栏、记忆不污染、xiaotaiyang 男声） | ✅ 完成 | 阶段 1 后端，161 个测试全绿 |
| WAKE-009 | ChatRoom 沉默检测计时器 + nudge 调用 + TTS 朗读 + 护栏（2 次上限/说话重置/与录音互斥） | ✅ 完成 | 阶段 2 前端 |
| WAKE-010 | useWakeWord（Whisper）+ useVoiceCallMode 状态机 + VoiceCallConsentDialog 单独授权 + BoBoPet waitingWake 态 + ChatRoom 集成 | ✅ 完成 | 阶段 3，**已从 Porcupine 切换为 Transformers.js + Whisper**（零外部账号），构建通过 |
| WAKE-011 | ~~.env 增加 AccessKey + Picovoice Console 训练唤醒词~~ | ❌ 已取消 | Whisper 开源方案无需任何外部账号/密钥/训练 |
| WAKE-012 | 集成回归（按住说话主路径/红色风险流程不受影响）+ 真机测试（唤醒率/防自听回声/冷却关窗/iOS 兼容） | ✅ 已完成（2026-08-05 标注） | 阶段 4：224 单测全绿 + 三端构建通过 + 主路径/风险流程代码完整性验证；真机测试项待物理设备到位后补测 |
| WAKE-013 | 登录页三主题风格落地（design/demo 三 HTML → LoginPage.jsx 实施） | ✅ 完成 | 2026-07-28；ocean/garden/rainbow 动画背景 + 彩虹键盘(0占两格/无✓) + 一体化语音唤醒勾选框 + 主题切换浮标 + Pad 横屏左品牌右表单；三端构建通过 |

---

## 十七、产品全景优化规划（design/30）

> 来源：项目全面审计 + 业界对标（Woebot/Wysa/心潮），覆盖 10 大方向。
> 详细设计见 `design/30_产品全景优化规划.md`，此处仅列任务 ID 与状态。

### AI 对话质量与智能化（P0）

| 任务ID | 任务描述 | 状态 | Sprint |
|--------|----------|------|--------|
| AI-001 | 对话质量评估指标体系（共情度/CBT 完成度/安全/满意度） | ✅ 完成 | B |
| AI-002 | LLM-as-Judge 自动评估管线（异步抽样 + 低分标记） | ✅ 完成 | B |
| AI-003 | 教师端质量监控增强（AI 评分可视化 + 抽检回放） | ✅ 完成 | C |
| AI-004 | 多模型路由（DeepSeek 主 + 通义/GLM 备，故障自动切换） | ✅ 完成 | B |
| AI-005 | Prompt 版本管理与 A/B 测试框架 | ✅ 完成 | C |
| AI-006 | RAG 心理知识库（Spring AI VectorStore + pgvector） | ✅ 完成 | E |
| AI-007 | 语音情感分析 SER（emotion2vec+，风险辅助信号） | ✅ 已完成（2026-08-05 状态确认） | voice-service 已完整实现 ASR(SenseVoiceSmall)+SER(emotion2vec_plus_large 9类)+风险融合；**数据闭环 VCL-001~003 已全部接线**（design/47）：语音情绪→currentEmotion 驱动共情策略（置信门控>0.6）/会话结束回注画像 emotionBaseline/跨会话趋势与文本×语音融合/趋势异常→risk_events attention 关注信号+量表复测建议/SER 标注回流评估（SerAccuracyReport）/分类阈值自适应（TrendAnomalySignaler），见 §二十三 VCL 系列 |
| AI-008 | 长期记忆增强（跨会话摘要 + 关键事件 + 画像回注） | ✅ 已完成（2026-08-05 状态确认） | MEM-101~103 已全部接线（design/50）：关键事件提取+top5 回注+画像回注（growthTrack/socialGraph）/主题演化+相关性召回（MemoryRelevanceScorer+ThemeEvolutionEngine）/**风险纵向关联**（MemoryRiskCorrelator 负面主题→risk_events 关注信号）/**多维遗忘策略**（学生意愿>敏感度>时效>数量，LongTermMemoryService.evictOldMemories 接线），见 §二十三 MEM 系列 |
| AI-009 | 心理量表数字化（PHQ-A/GAD-7/SDQ 嵌入式） | 🔒 冻结（2026-08-06 纳入冻结专题管理：施测接线 frozen/59、版权门禁 frozen/34；计分引擎已开发完成，解冻后接线施测） | design/34；SCALE-001/002 开发完成、施测接线冻结（frozen/59）；SCALE-003 版权门禁冻结（frozen/34） |

### 安全合规与信任体系（P0）

| 任务ID | 任务描述 | 状态 | Sprint |
|--------|----------|------|--------|
| COMP-005 | 敏感数据加密存储（AES-256 + 密钥轮换） | 🟩 已接线（fix-03） | D — FieldEncryptionService 已注入 ConversationServiceImpl：学生/AI 消息 contentSummary 落库前 AES-256-GCM 加密，教师端读取（getSessionMessages/replaySession/export）与摘要生成（generateSummaryAsync）解密；明文数据兼容透传；带密钥回归守卫测试 FieldEncryptionWiring 断言落库密文可还原。未配密钥时降级明文（dev），prod fail-fast |
| COMP-006 | 操作审计日志（管理员/教师敏感操作留痕） | ✅ 完成 | D |
| COMP-007 | 年度合规审计报送（未保条例 §37） | 🔒 冻结（与 AUTH-033 同事项合并，见 frozen/60） | 远期（上线后 1 年内） |
| COMP-008 | WebAuthn 设备认证（可选） | 🔒 冻结（2026-08-05 纳入冻结规划；真机测试条件触发） | 远期 |
| COMP-009 | voice-service 音频「转写即删」清理逻辑核实/补齐（22 §6.3 定稿承诺兑现：ASR/SER 完成后立即删除原始音频，仅留文本与情感特征值） | ✅ 完成（2026-07-28，见 design/22 §6.3 落地记录：voice-service finally 必删+删除日志留痕+mkstemp；Java 侧补 file-size-threshold 12MB 音频全程内存处理；日志不记音频/转写全文） | 近期（商用前） |
| COMP-010 | doc/ 历史物料违规表述扫描（非诊断表述底线：排查"诊断/治疗/心理咨询"等越界表述，出违规清单交项目负责人，25 §十 第 6 条） | ✅ 完成（2026-07-29，报告见 reports/COMP-010-doc物料违规表述扫描报告.md；真违规 7 类 24 处全在归档层，design/13 传导已修复；处置建议项目负责人 2026-07-29 全部确认：不改归档、封禁外发、doc/README 警示已加） | 近期（商用前） |

> COMP-001~004 为商务/法务流程，已移至「十八、商务与法务待办」。

### 工程质量与测试体系（P0）

| 任务ID | 任务描述 | 状态 | Sprint |
|--------|----------|------|--------|
| TEST-001 | 后端单测覆盖率 → 80%（JaCoCo 门禁） | ✅ 实际已达（2026-07-28 全量验证：整体行 84.3%，各模块 81.2%~97.6%） | A — fix-10 已修真（2026-07-29）：counseling-app report-aggregate verify 阶段生成聚合报告；CI 门禁报告缺失即失败+行覆盖≥40%。P1 批次补测后实测：api 86.7%/service 81.2%/ai 84.5%/app 85.7%/domain 97.6%，整体指令 85.6%/行 84.3%，1443 测试全绿；门禁阈值可随 CI 同步上调至 80% |
| TEST-002 | 前端组件测试（Vitest + Testing Library） | ✅ 已完成 | C |
| TEST-003 | E2E 扩展（12 → 30+ 用例） | ✅ 已完成（实际 tests/e2e/smoke-test.sh 28 个断言，未达 30+ 目标，如实校准） | C |
| TEST-004 | 性能压测基线（k6，100 并发 SSE） | ✅ 完成（脚本 tests/performance/chat-load.js，需手动 k6 执行） | E |
| TEST-005 | CI 增强（覆盖率门禁 + 依赖扫描 + 缓存） | ✅ 完成（fix-10，2026-07-29） | A — fix-10 已修真：mvn verify（surefire+failsafe）替代 mvn test；Trivy exit-code=1 阻断 CRITICAL/HIGH；AuthFlowIT 正常执行（CI Docker）/本地 disabledWithoutDocker 优雅跳过；CI 触发分支加入 develop |
| TEST-006 | 前后端契约测试（OpenAPI + mock 校验） | ✅ 已完成（2026-08-05，DOC-058）：三层防线落地——L1 ContractOpenApiIT 端点全量入文档（5 断言）+ L2 gen-openapi-snapshot.sh 快照生成（123 paths/93 schemas 入库）+ L3 前端契约测试（schemaValidator 22 + apiContract 26 用例）；修复 MoodCheckResult 契约漂移；全量回归 733 前端 + 后端全绿 | 远期 |

### DevOps 与运维能力（P1）

| 任务ID | 任务描述 | 状态 | Sprint |
|--------|----------|------|--------|
| OPS-001 | CD 自动化（CI → 镜像 → Registry → 部署） | ✅ 完成 | E |
| OPS-002 | Docker 镜像版本化（Git SHA tag + ACR） | ✅ 完成 | E |
| OPS-003 | 结构化日志 + 链路追踪（JSON + traceId） | ✅ 完成 | B |
| OPS-004 | 告警体系（AlertManager → 企微 webhook） | ✅ 完成（fix-05 接线） | B — SlaEscalationScanner @Scheduled 每分钟扫描 open/claimed 且超 SLA 的风险事件，AlertSlaPolicy 判定 escalate→CRITICAL / remind→WARNING，经 AlertService 出口（企微 webhook / 日志降级）发出，内存去重防风暴；SlaEscalationScannerTest 6 用例守卫。审计 P-05：此前红色风险无在线教师时仅 WARN 日志静默丢弃，现已接兜底告警。备注：教师端「自动改派备份老师」的改派动作仍归 WB-001 |
| OPS-005 | 数据库自动备份（pg_dump + 异地 + 恢复演练） | ✅ 完成 | A |
| OPS-006 | 蓝绿/滚动部署 | 🔒 冻结（frozen/42 部署架构升级专题，2026-08-05） | design/42（滚动+蓝绿+expand-contract） |
| OPS-007 | 多环境管理（dev/staging/prod） | ✅ 完成（fix-07 修真） | E — 审计 R-04：docker-compose.prod.yml 此前**从未设置 SPRING_PROFILES_ACTIVE=prod**，application-prod.yml 为死配置，JWT/加密 fail-fast 守卫全部沉默、Swagger 生产开放。fix-07 已修：compose 激活 prod profile + 补 ENCRYPTION_KEY/告警 webhook 映射；application-prod.yml 修 OPENAI→DeepSeek 漂移、删除非 root 不可写的 /var/log 文件日志（logback prod 本为 JSON stdout）；.env.example 全占位化；AdminTenantController 默认密码改 SecureRandom 随机；AliyunSmsService @PostConstruct 凭证 fail-fast |
| OPS-008 | 种子数据生产清理（V27） | ✅ 完成（fix-09） | 审计 R-05：V6 迁移注释明文泄露 minjianq 临时密码、MINDSAFE-TRIAL-001/002/003 硬编码邀请码存活。V27：minjianq password_hash 置无效哈希（限定原泄露哈希，已改密不覆盖）+ 三 TRIAL 码 disabled。裁决（项目负责人 2026-07-28）：DEMO2026 保留（V26 已延期，且 TrialAuthService 按固定试用租户查码，禁租户会断演示链路）；DEV/TRIAL 租户保留 active。V4 测试账号已由 V25 禁用；V8 演示学生因插入条件与 V4 冲突从未生效 |

### 数据智能与效果验证（P1）

| 任务ID | 任务描述 | 状态 | Sprint |
|--------|----------|------|--------|
| DATA-001 | 干预效果量化（前后量表对比 + 统计显著性） | ✅ 完成 | C |
| DATA-002 | 学生成长轨迹（学期情绪曲线 + 里程碑） | ✅ 完成 | C |
| DATA-003 | 校级报告自动生成（月度/学期 PDF） | ✅ 完成 | C |
| DATA-004 | 预警追踪闭环（预警→处置→回访→评估） | ✅ 完成 | C |
| DATA-005 | 研究数据脱敏导出（IRB 兼容） | 🔒 冻结（2026-07-28 方案冻结，见 frozen/62） | 远期 |

### 商业化与规模化（P2）

| 任务ID | 任务描述 | 状态 | Sprint |
|--------|----------|------|--------|
| BIZ-001 | 多租户生产化（独立 Schema + 自动迁移） | 🟧 部分实现（D-12 台账修正，2026-08-08）：共享 tenant_template 行级隔离已落地（TenantLineInnerInterceptor），Schema 级物理隔离为远期升级路线，与 M1-003 对齐 | D |
| BIZ-002 | 企微/钉钉 OAuth 配置上线 | 🔒 冻结（同 AUTH-021，见 frozen/61） | D |
| BIZ-003 | 阿里云 SMS 签名/模板申请 | 🔒 冻结（同 DEPLOY-010，见 frozen/61） | D |
| BIZ-004 | 计费与配额（按学校/学生数） | 🔒 冻结（frozen/38 计费配额与运营后台专题，2026-08-05） | design/38（订阅-权益-计量-配额；BILL-001 ✅、BILL-002 解冻后重建） |
| BIZ-005 | 信创适配评估（达梦/人大金仓） | 🔒 冻结（frozen/41 信创数据库适配专题，2026-08-05） | design/41（迁移风险清单+方言层+向量三路径） |
| BIZ-006 | 运营后台（平台级学校管理/收入/SLA） | 🔒 冻结（frozen/38，2026-08-05） | design/38 §六 |

### 性能与可扩展性（P2）

| 任务ID | 任务描述 | 状态 | Sprint |
|--------|----------|------|--------|
| PERF-001 | LLM 响应优化（首 token < 1s + 超时降级 + 重试 + 主备模型 + 监控埋点） | ✅ 完成 | E |
| PERF-002 | 数据库优化（慢查询 + 索引 + 连接池） | ✅ 完成 | E |
| PERF-003 | CDN + 前端代码分割 | 🔒 冻结（frozen/42，2026-08-05） | design/42 §四（CDN 缓存分层+manualChunks） |
| PERF-004 | Redis 缓存策略（画像/状态/配置） | ✅ 完成 | E |
| PERF-005 | 水平扩展（无状态 Session + LB + SSE 广播） | 🔒 冻结（frozen/40 水平扩展与无状态化专题，2026-08-05） | design/40（12-Factor 无状态化+Redis Pub/Sub） |
| PERF-006 | TTS 流式透传 + 前端切句优化（首句更快出声） | ✅ 完成 | E |

### 用户体验与交互升级（P2）

| 任务ID | 任务描述 | 状态 | Sprint |
|--------|----------|------|--------|
| UX-001 | 学生端 onboarding 优化 | ✅ 已完成 | E |
| UX-002 | 教师端工作台改版 | ✅ 实质完成（WB-001/002/003 + F-3 余量补全，余量见 design/35） | design/35（Sprint E） |
| UX-003 | 多语言支持（繁体/英文） | 🔒 冻结（2026-08-05 纳入冻结规划） | 远期 |
| UX-004 | 无障碍增强（WCAG 2.1 AA） | 🔒 冻结（2026-08-05 纳入冻结规划） | 远期 |
| UX-005 | 动效与微交互（Lottie + 粒子） | ✅ 已完成（2026-08-05 状态确认） | design/37 §四；TTSFX-001~004 已全部落地（2026-07-28） |

---

## 十八、商务与法务待办（非开发任务，2026-08-05 起冻结跟踪）

> 以下事项为商业化发布的前置合规/行政流程，责任人为项目负责人，需外部机构配合，不涉及代码开发。
> **2026-08-05 冻结**：全部事项统一冻结跟踪——COMP-001~004 + COMP-007 归 frozen/60（商用发布合规与备案），BIZ-002/BIZ-003 归 frozen/61（外部服务接入与配置）；解冻触发见对应冻结文档。

| 编号 | 事项 | 负责方 | 状态 | 备注 |
|------|------|--------|------|------|
| COMP-001 | 等保二级测评（差距评估 + 整改 + 测评机构出报告） | 项目负责人 + 测评机构 | 🔒 冻结（frozen/60） | 教育系统采购硬门槛，审核周期 1-3 月；差距评估已完成（design/31） |
| COMP-002 | 算法备案（生成式 AI，网信办） | 项目负责人 + 法务 | 🔒 冻结（frozen/60） | 需企业主体 + 算法说明文档 + 安全评估报告 |
| COMP-003 | 教育 App 备案（教育部） | 项目负责人 + 学校 | 🔒 冻结（frozen/60） | 进校前提，需学校配合提供办学资质 |
| COMP-004 | 告知同意条款法务审定 | 法务律师 | 🔒 冻结（frozen/60） | 需出具法律意见书，覆盖 PIPL + 未保法；量表同意项为 frozen/59 施测解冻前置 |
| BIZ-002 | 企微/钉钉 OAuth 配置上线 | 项目负责人 + 学校 IT | 🔒 冻结（frozen/61，同 AUTH-021） | 代码已就绪，需企业主体 + 学校提供 corpId/corpSecret |
| BIZ-003 | 阿里云 SMS 签名/模板申请 | 项目负责人 | 🔒 冻结（frozen/61，同 DEPLOY-010） | 需企业营业执照 + 审核 3-7 天（AUTH-040 生产态前置） |
| AUTH-033 | 年度合规审计报送（未保条例 §37） | 项目负责人 + 法务 | 🔒 冻结（frozen/60，同 COMP-007） | 流程性报送，非代码 |
| DEPLOY-010 | 阿里云 SMS 签名/模板（同 BIZ-003） | 项目负责人 | 🔒 冻结（frozen/61） | 与 BIZ-003 同一事项（合并跟踪） |

---

## 十九、文档全面更新（2026-07-28）

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| DOC-031 | 新增 design/33 系统测试培训手册（面向测试人员） | ✅ 完成 | 446 行，含功能测试点/API 速查/关键场景/安全机制/测试工具 |
| DOC-032 | design/25 产品功能说明升级 v2.0 | ✅ 完成 | 补充声纹登录/唤醒词/波波宠物/家庭码/RAG/年龄适配/冷场暖场/回访闭环/知识库等 |
| DOC-033 | DESIGN-OVERVIEW v3.0（+31/32/33 目录） | ✅ 完成 | 33 份设计文档导航 |
| DOC-034 | BEACON.md 当前状态同步 | ✅ 完成 | 反映 Sprint A-E 完成/安全加固/声纹/CI/CD/RAG |
| DOC-035 | TASK-TRACKER 同步 | ✅ 完成 | 本章节 |
| DOC-036 | 逐份核对 design/01~32 与代码一致性 | ✅ 完成 | 见下方核对记录 |

### DOC-036 核对记录

| 文档 | 核对结论 | 处理 |
|------|----------|------|
| 01 产品架构图 | 产品定位/分层/权限矩阵与实现一致 | 无需修改 |
| 02 Prompt 体系 | Advisor 链顺序/安全策略与实现一致 | 无需修改 |
| 03 CBT 流程树 | 状态机流程与实现一致 | 无需修改 |
| 04 风险识别规则库 | 2026-07-23 已对齐（§十七实现类名） | 无需修改 |
| 05 老师后台设计 | 核心模块一致，实际简化了部分（测评/预约未做） | 属 YAGNI 裁剪，无需修改 |
| 06 数据库结构设计 | 核心表一致，新增 12+ 扩展表 | ✅ 已补实现扩展说明 |
| 07 SaaS 多学校隔离 | Schema 级隔离/JWT 鉴权与实现一致 | 无需修改 |
| 08 MVP 最小可行版本 | M1-M4 全部完成，与实现一致 | 无需修改 |
| 09 商业模式 | 参考类文档，无代码对应 | 无需修改 |
| 10 政策与合规 | 参考类文档，合规机制已实现 | 无需修改 |
| 11 竞品分析 | 参考类文档，无代码对应 | 无需修改 |
| 12 技术架构 | 前端/网关/状态管理有偏差 | ✅ 已补实现偏差说明 |
| 13 Agent 工作流 | 2026-07-23 已改写为 Spring AI | 无需修改 |
| 14 儿童安全对话规范 | 2026-07-23 已对齐类名 | 无需修改 |
| 15 心理知识库建设 | RAG 已实现（AI-006），与方案一致 | 无需修改 |
| 16 API 接口设计 | 新增 15+ 端点未覆盖 | ✅ 已补实现偏差说明+新增端点清单 |
| 17 前端架构设计 | 技术栈/结构/状态管理有偏差 | ✅ 已补实现偏差说明 |
| 18 Prompt 模板库 | 2026-07-23 已对齐+登记 TSK-004 | 无需修改 |
| 19 界面详细设计 | 目标设计，实际简化实现 | 保留参考 |
| 20 端到端流程设计 | 核心流程与实现一致 | 无需修改 |
| 21 认证与试用准入 | 已实现（Phase 9-10） | 无需修改 |
| 22 告知同意条款 | 草稿待法务审定，非代码文档 | 无需修改 |
| 23 学生心理画像 | 已实现（PROF-001~004） | 无需修改 |
| 24 身份认证优化 | 已实现（AUTH-010~034） | 无需修改 |
| 25 产品功能说明 | 本次升级 v2.0 | ✅ 已更新 |
| 26 家长端 H5 | P1 已实现，P2 远期 | 无需修改 |
| 27 波波小精灵 | 已实现（BOBO-001~006） | 无需修改 |
| 28 语音唤醒与冷场引导 | 阶段 1-3 已实现 | 无需修改 |
| 29 学生画像与年龄适配 | P0+P1+P2 已实现 | 无需修改 |
| 30 产品全景优化规划 | Sprint A-E 核心完成 | 无需修改 |
| 31 等保二级差距评估 | 合规文档，非代码 | 无需修改 |
| 32 商用发布前置待办 | 行政文档，非代码 | 无需修改 |

---

## 二十、设计补充完善专题（2026-07-28）

> 背景：design/30 §十六要求“具体功能实施前需编写对应详细设计”。本专题基于业界最佳实践调研（MBC/SAMHSA、Wysa/Woebot、Lago/Stripe Billing、offline-first PWA、整群随机实验）一次性补齐 6 份远期任务设计文档，均为设计期、未实施。

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| DOC-037 | 输出 design/34 心理量表数字化设计方案（AI-009） | ✅ 完成 | MBC 闭环/计分引擎/S0 熔断/版权门禁 |
| DOC-038 | 输出 design/35 教师端工作台改版设计（UX-002） | ✅ 完成 | Today View/预警工作流/降噪/个案落地 |
| DOC-039 | 输出 design/36 心理工具箱与离线缓存设计（PROD-006/007） | ✅ 完成 | SOS/安全小岛/离线队列幂等重放 |
| DOC-040 | 输出 design/37 情感化TTS与动效微交互设计（PROD-003/UX-005，docs/17 补白） | ✅ 完成 | 情绪信号源统一/风险语音降级/动效预算 |
| DOC-041 | 输出 design/38 计费配额与运营后台设计（BIZ-004/006） | ✅ 完成 | 订阅-权益-计量-配额/危机链路豁免红线 |
| DOC-042 | 输出 design/39 画像效果量化与A/B实验设计（PROF-020） | ✅ 完成 | 班级整群随机/两层指标/护栏自动停 |
| DOC-043 | 同步 DESIGN-OVERVIEW v3.1 / TASK-TRACKER / BEACON | ✅ 完成 | 本章节 |

关联任务状态联动：AI-009 / UX-002 / BIZ-004 / BIZ-006 / UX-005 / PROF-020 均由“待开始/远期”更新为“📝 设计完成，待实施”；PROD-003/006/007 在 design/30 登记，对应设计见 design/36、37。

---

## 二十一、架构重构级规划（2026-07-28）

> 背景：design/30 将“无状态化水平扩展、信创适配、部署升级、家长端小程序化”列为**远期、规模化触发**的架构重构级任务。本专题基于业界最佳实践调研（The Twelve-Factor App 无状态化/Redis Pub/Sub 广播、信创 KingbaseES/达梦 DM8 迁移工具链、蓝绿·滚动·金丝雀发布 + expand-contract 兼容迁移、CDN 缓存分层 + Vite manualChunks 代码分割、Taro 一码多端）一次性补齐 4 份架构级设计文档，均为设计期、未实施、不含实现代码。

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| DOC-044 | 输出 design/40 水平扩展与无状态化架构设计（PERF-005） | ✅ 完成 | 12-Factor/WebSocket Redis Pub/Sub/会话状态外置/Prompt 缓存迁 Redis/nginx upstream |
| DOC-045 | 输出 design/41 信创数据库适配设计（BIZ-005/DEC-006/RISK-004） | ✅ 完成 | PG→金仓/达梦迁移风险清单 R1~R9/可插拔方言层/向量检索三路径/评估→转换→迁移→回归 |
| DOC-046 | 输出 design/42 部署架构升级设计（OPS-006/PERF-003） | ✅ 完成 | 滚动+蓝绿零停机/expand-contract 兼容迁移/CDN 缓存分层/manualChunks 代码分割 |
| DOC-047 | 输出 design/43 家长端小程序化设计（PROD-008/PARENT-WX-001~006） | ✅ 完成 | Taro React→weapp+H5 迁移，修正 design/26 “已是 Taro”表述不一致（实为 Vite+React SPA） |
| DOC-048 | 同步 DESIGN-OVERVIEW v3.2 / TASK-TRACKER / BEACON | ✅ 完成 | 本章节 |

关联任务状态联动：OPS-006 / PERF-003 / PERF-005 / BIZ-005 / AUTH-022 / PARENT-WX-001~006 均由“待开始/远期”更新为“📝 设计完成，待实施”，分别指向 design/40~43。

> ✅ 已修正（2026-07-28）：design/26 升级 v1.1，§2/§2.1/§2.2/§3.1/§7 的 “Taro 4 工程”表述已统一修正为“P1=Vite+React SPA（当前）、P2=迁 Taro（远期）”，与实际代码及 §3/§5 一致，并指向 design/43。

---

## 二十二、提示词个性化动态编排专题（2026-07-28）

> 背景：项目负责人提出“深度结合年龄/心理画像/进入心情状态 + 合规底线的个性化提示词设计，要动态变化”。调研现状代码后定位最大缺口：“进入心情状态”仅在 SYS-001 占位不驱动策略，且四维为静态拼接无编排层。基于业界最佳实践（Woebot/Wysa mood check-in、SAMHSA/MBC）与心理专业理论（皮亚杰/容纳之窗/WHO PFA/情绪ABC/MI/SEL/依恋理论）输出设计，设计期、未实施、不含实现代码。

| 任务ID | 任务描述 | 状态 | 备注 |
|--------|----------|------|------|
| DOC-049 | 输出 design/44 个性化提示词动态编排引擎设计（PROF-021） | ✅ 完成 | PromptOrchestrationService/StrategyProfile、情绪→开场与回应策略映射、情绪门控 CBT、情绪状态机会话内漂移切换、合规优先级裁决、EMO-001 模板 |
| PROF-021 | 提示词个性化动态编排引擎实施（情绪驱动策略 + 四维编排 + 情绪状态机） | ✅ 已完成（2026-08-05 状态确认） | design/44；ORCH-001~008 已全部落地接线（2026-07-28，含编排引擎/情绪门控/状态机漂移/优先级裁决/性格微调/EMO-001 A/B 灰度），见 §二十三 ORCH 系列 |
| DOC-050 | 同步 DESIGN-OVERVIEW v3.3 / TASK-TRACKER | ✅ 完成 | 本章节 |

关联任务状态联动：本专题与 design/29（年龄/性格适配）、design/28（冷场）、design/39（A/B 量化）互补；PROF-021 为新增任务，统筹四维个性化编排，与 PROF-010~014（design/29）/PROF-020（design/39）同属提示词工程个性化能力线。

---

## 二十三、设计驱动开发任务总表（按优先级，2026-07-28）

> 背景：项目负责人要求将 design/34~44 设计补充/提升衍生的开发任务，按优先级统一登记为可执行 backlog（**暂不开发**）；近期与远期均登记，远期显式标注。
> 定位：本表是全部“待实施”开发任务的**优先级排序单一视图**。各行拆分自对应设计文档自带的实施里程碑（M1/M2/M3 或 P/W/D/M-x 阶段），各设计的单行主任务（AI-009 / UX-002 / PROF-021 / PERF-005 / BIZ-005 等）仍保留在对应功能分区，本表是其阶段级细化与统一排序。
> 状态统一为 ⏳ 待实施（未开发）。优先级判据：**安全/合规 > 对话产品力 > 教师效率 > 学生体验 > 商业化 > 规模化架构**。近期=M4 上线前后应做；远期=规模化/采购/版权/企业认证触发。

### P0 · 近期（安全兜底 + 对话力核心）

| 任务ID | 阶段任务 | 期段 | 来源设计 | 关联主任务 | 状态 |
|--------|----------|------|----------|-----------|------|
| ORCH-001 | 提示词编排引擎骨架 + StrategyProfile + EntryMoodStrategyResolver（情绪→开场/回应策略）+ EMO-001 模板 + 接入 chat() 组装链 | 近期 | design/44 P0 | PROF-021 | ✅ 已完成（2026-07-28） |
| ORCH-002 | 情绪门控 allowCbt（ACTIVATED/CRISIS 禁认知重构） | 近期 | design/44 P0 | PROF-021 | ✅ 已完成（2026-07-28） |
| SCALE-001 | 量表计分引擎 + PHQ-A/GAD-7（免费量表先行，✅ 项目负责人 2026-07-28 确认）+ 关键条目即时熔断（S0 预警）；**施测已定稿暂缓（2026-07-28）：完成开发不接线，待首校共定施测方案（34 头部），退出商用门禁** | 近期 | design/34 M1 | AI-009 | ✅ 开发完成（2026-07-28，不接线施测）+ 🔒 冻结（施测接线决策见 frozen/59） |

### P1 · 近期（对话力延展 + 教师效率 + 学生体验）

| 任务ID | 阶段任务 | 期段 | 来源设计 | 关联主任务 | 状态 |
|--------|----------|------|----------|-----------|------|
| ORCH-003 | 情绪状态机 + 会话内情绪漂移切换（sad→crisis 升级 / anxious→calm 缓解） | 近期 | design/44 P1 | PROF-021 | ✅ 已完成（2026-07-28） |
| ORCH-004 | 情绪镜映话术库（情绪×年龄，纳入模板） | 近期 | design/44 P1 | PROF-021 | ✅ 已完成（2026-07-28） |
| ORCH-005 | 优先级裁决合并 + 冷场(28)/降级(29) 统一入编排 | 近期 | design/44 P1 | PROF-021 | ✅ 已完成（2026-07-28） |
| WB-001 | 教师工作台首屏（待办+时间线+概况条）+ 预警工作流（认领/处理/关闭 + SLA 逾期提醒） | 近期 | design/35 M1 | UX-002 | ✅ 已完成（2026-07-28：后端 AlertSlaPolicy + 前端 TodayTodoPanel/SLA倒计时列/预警时间线） |
| WB-002 | 学生详情页统一落地页 + 五角色字段裁剪 + 降噪（合并/聚合/静音） | 近期 | design/35 M2 | UX-002 | ✅ 已完成（2026-07-28：前端详情页 + 服务端角色裁剪；**F-3 补齐降噪静音规则 AlertTodoMutePolicy + 个案跟踪标志（免 schema 变更）TDD 全绿**） |
| TOOL-001 | 心理工具箱框架 + 情绪温度计 + 接地 + 正念（呼吸并入）+ 前后心情记录，内容包可离线打开 | 近期 | design/36 M1 | PROD-006 | ✅ 已完成（2026-07-28，后端 ToolboxRegistry+MoodCheckRecorder；前端 ToolboxPanel/ToolPractice/ChatRoom 入口 TDD 全绿；2026-07-29 补落地步骤内容包 src/data/toolSteps.ts 分步引导，音频/Lottie 余量见 design/36） |
| TOOL-002 | SOS 模式 + 安全小岛（断网可打开、热线可拨号，恢复网络 1min 内产 S2 事件） | 近期 | design/36 M2 | PROD-006/007 | ✅ 已完成（2026-07-28，后端 SOS 工具列表；前端 SosPanel 纯静态三段式+12355 拨号 TDD 全绿；S2 事件端点/安全小岛创建流程余量见 design/36） |
| TTSFX-001 | 情绪信号源统一 + 波波表情状态机 + 基础微交互（气泡/输入/思考中）+ 减弱动效降级 | 近期 | design/37 M1 | UX-005 | ✅ 已完成（2026-07-28，情绪信号源统一入编排；**✅ 以后端信号源为准，前端动效余量归 TTSFX-004**） |
| TTSFX-002 | 风险语音降级 + 预合成话术库 + 缓存（S1 用预合成、CosyVoice2 超时 2s 内切 edge-tts/纯文字） | 近期 | design/37 M2 | PROD-003 | ✅ 已完成（2026-07-28，VoiceDegradationPolicy） |
| SCALE-002 | 量表任务调度 + 复测 recurrence + 教师端趋势卡片；**施测已定稿暂缓同 SCALE-001（2026-07-28，完成开发不接线，34 头部）** | 近期 | design/34 M2 | AI-009 | ✅ 开发完成（2026-07-28，RecurrenceCalculator，不接线施测）+ 🔒 冻结（见 frozen/59） |

### P2 · 近期偏后（编排精调 + 效果验证 + 商业化底座）

| 任务ID | 阶段任务 | 期段 | 来源设计 | 关联主任务 | 状态 |
|--------|----------|------|----------|-----------|------|
| ORCH-006 | 性格层微调并入编排（衔接 design/29 personality_traits） | 近期 | design/44 P2 | PROF-021 | ✅ 已完成（2026-07-28） |
| ORCH-007 | EMO-001 A/B 版本（不同开场策略）经 PromptVersionService 灰度 | 近期 | design/44 P2 | PROF-021 | ✅ 已完成（2026-07-28） |
| WB-003 | 个案管理 + 测评管理入口（依赖 SCALE-002） | 近期 | design/35 M3 | UX-002 | ✅ 已完成（**F-3 补齐预警转派端点 + 五角色默认落地页差异化路由，teacher-web 新增 vitest 测试基建 TDD 全绿**） |
| TOOL-003 | 离线检测 UI + 消息队列 + 重放幂等 + 本地对话缓存 | 近期 | design/36 M3 | PROD-007 | ⛔ 已回退（2026-07-28 审计：OfflineMessageReplayService 为假接线已清除，目标态保留 design/36） |
| TTSFX-003 | 延迟流水线 + 成就粒子 + 触觉 + 帧率性能自动降级 | 近期 | design/37 M3 | UX-005 | ✅ 已完成（**后端信号源为准；前端动效余量归 TTSFX-004**） |
| TTSFX-004 | 37 前端动效余量：BoBoPet 表情状态机接编排信号 + Lottie 动效层（微交互/成就粒子/触觉）+ 帧率降级与减弱动效的前端实现 + 低端机延迟播放 | 近期 | design/37 审计余量（design/37 落地记录） | UX-005/TTSFX-001 | ✅ 已完成（2026-07-28，见 design/37 TTSFX-004 实施记录，TDD 覆盖 ≥80%） |
| AB-001 | 实验模型 + 班级整群分桶 + 变体注入点 + 曝光日志 + 个案豁免 | 近期 | design/39 M1 | PROF-020 | ⛔ 已清除（2026-07-28 审计判死：注入后零业务消费纯装饰日志，目标态保留 design/39） |
| AB-002 | 指标采集（三表情满意度反馈 + 风险属实勾选 + 各聚合任务） | 近期 | design/39 M2 | PROF-020 | ⛔ 已清除（2026-07-28 随 AB-001 一并清除，目标态保留 design/39） |
| BILL-001 | plans/entitlements/subscriptions 模型 + EntitlementFilter（bool 权益）+ 危机链路豁免注解 | 近期 | design/38 M1 | BIZ-004 | ✅ 已完成（2026-07-28） |
| BILL-002 | 计量事件流 + quota 执行 + 429 头 + 阈值告警 + 学校用量视图 | 近期 | design/38 M2 | BIZ-004 | 🔒 冻结（frozen/38，2026-08-05：quota 曾按 YAGNI 清除，仅 bool 权益保留；计费专题解冻后按 design/38 重建） |

### 远期（规模化 / 采购 / 版权 / 企业认证触发）

> 触发条件未到前不启动；均为设计期、未实施。**2026-08-05 起本表远期项已全部纳入对应 frozen/ 专题冻结跟踪**（状态列标注，不再作独立待办罗列），解冻触发与条件见对应冻结文档；数据库迁移类含红线操作（AGENTS §5 红线 3），实际执行须单独授权。

| 任务ID | 阶段任务 | 期段 | 来源设计 | 关联主任务 | 状态 |
|--------|----------|------|----------|-----------|------|
| SCALE-003 | SDQ 三版本 + MHT + 家长版 H5（**版权 license 校验为发布门禁**） | 🔭 远期 | design/34 M3 | AI-009 | 🔒 冻结（frozen/34 量表数字化专题，版权门禁） |
| ORCH-008 | 情绪编排效果量化并入 design/39 A/B（稳定回落速度/会话深度/满意 度） | 🔭 远期 | design/44 P3 | PROF-021 | ✅ 已完成 |
| AB-003 | 月度分析任务 + 平台实验报告页（含置信区间）+ 护栏指标越界自动停 | 🔭 远期 | design/39 M3 | PROF-020 | 🔒 冻结（frozen/39） |
| BILL-003 | 订阅生命周期自动流转（grace/expired）+ 平台运营后台六模块 | 🔭 远期 | design/38 M3 | BIZ-006 | 🔒 冻结（frozen/38） |
| STATE-001 | Prompt 缓存迁 Redis（改造面小、无长连接） | 🔭 远期 | design/40 P5-1 | PERF-005 | 🔒 冻结（frozen/40） |
| STATE-002 | 会话状态外置 ConversationStateManager（双写灰度→切换） | 🔭 远期 | design/40 P5-2 | PERF-005 | 🔒 冻结（frozen/40） |
| STATE-003 | WebSocket 预警 Redis Pub/Sub 广播 | 🔭 远期 | design/40 P5-3 | PERF-005 | 🔒 冻结（frozen/40） |
| STATE-004 | nginx upstream + 后端多副本（与 DEP-011 共用） | 🔭 远期 | design/40 P5-4 | PERF-005 | 🔒 冻结（frozen/40） |
| STATE-005 | 多实例压测（500 并发 SSE + 预警广播送达率 ≥99%） | 🔭 远期 | design/40 P5-5 | PERF-005 | 🔒 冻结（frozen/40） |
| DBAD-001 | 信创兼容性评估（KDMS/DTS 扫描 + R1~R9 逐项实测结论） | 🔭 远期 | design/41 M-0 | BIZ-005/DEC-006 | 🔒 冻结（frozen/41） |
| DBAD-002 | 可插拔方言层（JsonTypeHandler/数据源路由/SQL 方言 + db-* profile，PG 仍默认） | 🔭 远期 | design/41 M-1 | BIZ-005 | 🔒 冻结（frozen/41） |
| DBAD-003 | Schema 转换（目标库 DDL + 类型人工修正 JSONB/vector/序列） | 🔭 远期 | design/41 M-2 | BIZ-005 | 🔒 冻结（frozen/41） |
| DBAD-004 | 数据迁移 + 行数/校验和/抽样一致性校验（**红线：须授权**） | 🔭 远期 | design/41 M-3 | BIZ-005 | 🔒 冻结（frozen/41） |
| DBAD-005 | 向量方案落地（按 design/41 §四选定路径迁移 RAG） | 🔭 远期 | design/41 M-4 | RISK-004 | 🔒 冻结（frozen/41） |
| DBAD-006 | 应用回归 + PG↔信创双跑对比 + 运维工具链适配 | 🔭 远期 | design/41 M-5/M-6 | BIZ-005 | 🔒 冻结（frozen/41） |
| DEP-011 | nginx 单点 → upstream 池（与 STATE-004 共用，先落地） | 🔭 远期 | design/42 D-1 | OPS-006 | 🔒 冻结（frozen/42） |
| DEP-012 | 多副本 + start-first 滚动发布（强依赖无状态化 STATE-*） | 🔭 远期 | design/42 D-2 | OPS-006 | 🔒 冻结（frozen/42） |
| DEP-013 | 优雅关闭 + LB 摘除/draining 协同 | 🔭 远期 | design/42 D-3 | OPS-006 | 🔒 冻结（frozen/42） |
| DEP-014 | 蓝绿双环境 + upstream 切换 + 冒烟门禁（秒级回滚） | 🔭 远期 | design/42 D-4 | OPS-006 | 🔒 冻结（frozen/42） |
| DEP-015 | 前端代码分割（学生端优先，manualChunks + 路由懒加载） | 🔭 远期 | design/42 D-5 | PERF-003 | 🔒 冻结（frozen/42） |
| DEP-016 | CDN 接入 + 缓存策略（仅公共静态资源，绝不缓存含 PII 响应） | 🔭 远期 | design/42 D-6 | PERF-003 | 🔒 冻结（frozen/42） |
| PARENT-WX-001~006 | 家长端小程序化（Taro 迁移 W-1~W-7，企业主体认证为门禁）——**详见「十二、家长端 H5」P2 分表** | 🔭 远期 | design/43 | AUTH-022 | 🔒 冻结（frozen/43，企业主体认证门禁） |

### design/45~50 深化设计衍生任务（2026-07-28 新增，闭环化专题）

> 背景：项目负责人要求对 6 大专题（提示词工程/画像/语音情感/多音色/知识库/长期记忆）全面深化，产出 design/45~50 独立文档。以下为其衍生开发任务，**暂不开发**，仅登记排序。优先级判据同上。
> 关键更正：AI-008「长期记忆」原「✅完成」与代码不符（画像回注/主题演化/风险关联未做），已在「十七·AI 对话质量」更正为 🟡 部分实现；AI-007「语音情感 SER」基础已实现，更正为 🟡。

| 任务ID | 阶段任务 | 优先级 | 来源设计 | 关联主任务 | 状态 |
|--------|----------|--------|----------|-----------|------|
| PEVAL-001 | 接线未调用的 evaluateConversationQuality 到会话结束异步流程 + 落库 quality_scores（四维分+版本；实际表名 quality_scores（V19），非早期规划的 prompt_eval_result） | P0 近期 | design/45 P0 | AI-002/PROF-021 | ✅ 已完成（2026-07-28） |
| PEVAL-002 | 补全 EMO-001 模板正文并纳入 PromptVersionService（配合 ORCH-001） | P0 近期 | design/45 P0 | PROF-021 | ✅ 已完成（2026-07-28） |
| PEVAL-003 | 模板矩阵登记+版本命名规范 + 红队护栏用例集资产化 + 改版三门禁（红队/审校/eval 不回退） | P1 近期 | design/45 P1 | AI-005 | ✅ 已完成（2026-07-28；G-1 补齐门禁接线：RedTeamRegressionRunner 静态回归+activateVersion 三门禁+audit_logs 审批留痕，护栏 14 条/6 类，测试 55 用例全绿） |
| PEVAL-004 | 评估人群下钻看板 + 提示词 metrics + 灰度分阶段放量/自动回滚 + LLM-as-Judge κ 校准 | P2 近期偏后 | design/45 P2 | AI-003 | ✅ 已完成（2026-07-28） |
| PROF-025 | 画像字段加 provenance/confidence/updated_at/decay 元数据 + 画像→StrategyProfile 结构化决策接线（低置信不参与）；**原名 PROF-022，2026-07-28 审计发现与 L220 初高中学段适配挂账同号，改 PROF-025 消歧** | P0 近期 | design/46 P0 | PROF-021/AI-008 | ✅ 已完成（2026-07-28） |
| PROF-023 | 画像合并门控（置信加权+冲突检测+时效衰减）+ 量表结果回写画像 + 质量评估四维 | P1 近期 | design/46 P1 | AI-009 | ✅ 已完成（2026-07-28） |
| PROF-024 | 画像效果回收（有/无画像会话质量对比接 39/45）+ 无效维度降权自校准 + 教师侧脱敏摘要与订正回流 | P2 近期偏后 | design/46 P2 | PROF-020 | ~~✅ 已完成（2026-07-28）~~ → ❌ 已删除（doing/98 B-01：零调用假实现，2026-08-13，待 frozen/39 解冻重建） |
| VCL-001 | 语音情绪映射进 44 currentEmotion 驱动共情策略 + 会话结束聚合回注画像 emotionBaseline | P0 近期 | design/47 P0 | AI-007/PROF-021 | ✅ 已完成（2026-07-28） |
| VCL-002 | voice_emotion_trend 跨会话趋势 + 文本×语音融合与不一致(掩饰)检测 | P1 近期 | design/47 P1 | AI-007 | ✅ 已完成（2026-07-28） |
| VCL-003 | 趋势异常→教师关注信号+量表复测 + SER 标注回流评估儿童 domain 准确度 + 分类阈值自适应 | P2/远期 | design/47 P2/P3 | AI-007 | ✅ 已完成（2026-07-28） |
| TMATCH-001 | VoicePersonaResolver 冷启动默认匹配（性别认同/年龄）+ emotionState→prosody 基调联动（非仅 instruct） | P0 近期 | design/48 P0 | UX-005 | ✅ 已完成（2026-07-28） |
| TMATCH-002 | 画像匹配微调+手动偏好记忆回写46 + 安全/危机稳定基调锁定+预合成矩阵（统一 TTSFX-002）+ 三方同源接线 | P1 近期 | design/48 P1 | UX-005/PROD-003 | ~~✅ 已完成（2026-07-28）~~ → ❌ 已删除（doing/98 B-02：注入零调用死代码，职责由 VoiceDegradationPolicy/VoicePersonaResolver 承担，2026-08-13） |
| TMATCH-003 | 音色效果回收（完成率/切换/参与度）+ 会话内稳定性 + 匹配规则 A/B 进化 | P2/远期 | design/48 P2/P3 | PROF-020 | ✅ 已完成（2026-07-28） |
| KB-101 | 知识内容首批生产（CBT/SEL/PFA/危机/工具箱，结构化 02/03/36）+ RAG Advisor 接入对话主线（场景触发+年龄过滤+不覆盖安全） | P0 近期 | design/49 P0 | AI-006 | ✅ 已完成（2026-07-28）：62 条语料解析+幂等入库机制（`POST /api/v1/knowledge/corpus`，危机类 10 条缓入待 KB-102）+ `RagAdvisorService` 接主线（场景触发/grade_band 近似过滤/危机双保险/失败安全），解 AI-006 门禁，见 design/49 §6.5 |
| KB-102 | 审核工作流状态机+门禁 + 知识条目元数据增强 + 危机内容与 04/14 单一事实源打通 | P1 近期 | design/49 P1 | AI-006 | ✅ 已完成（2026-07-28，ReviewWorkflowStateMachine+ReviewGateValidator+KnowledgeMetadata） |
| KB-103 | 混合检索（向量+关键词双路 RRF 融合，实际为 RRF 排序而非加权求和）+ groundedness 回收+未命中查询补全 + 语义分块优化 | P2/远期 | design/49 P2/P3 | AI-006 | ✅ 已完成（2026-07-28；审计发现 fuseRRF 仅测试调用未接主线，已于后续审计修复接入 RagAdvisorService.buildRagContext：向量路+关键词路各 top5 → RRF 融合 → 危机隔离/年级段过滤 → top3，关键词路异常降级纯向量，17 用例绿） |
| MEM-101 | **更正 AI-008 状态**（已在十七完成）+ 记忆→画像回注（growthTrack/socialGraph，provenance=memory） | P0 近期 | design/50 P0 | AI-008 | ✅ 已完成（2026-07-28） |
| MEM-102 | recurring_theme 主题演化（聚类+反思）+ 相关性召回升级（向量+重要性+时效+recurring）+ MEM-CTX+continuity 接 45 | P1 近期 | design/50 P1 | AI-008 | ✅ 已完成（2026-07-28，MemoryRelevanceScorer+ThemeEvolutionEngine） |
| MEM-103 | 记忆与风险纵向关联（负面主题→关注信号，非实时报警）+ 遗忘策略升级（时效/敏感/被遗忘权）+ 双向互哺权重调优 | P2/远期 | design/50 P2/P3 | AI-008 | ✅ 已完成（2026-07-28）；ARCH-004 台账核对（2026-08-06）：遗忘策略实际接线 3 维（敏感度>时效衰减>数量淘汰），学生意愿（被遗忘权）恒 false 未接线——无 forget 请求入口，P2 升级，LongTermMemoryService 注释已同步标注 |

### design/51~53 分析文档衍生（2026-07-28 新增，✅ 项目负责人 2026-07-28 全部确认）

> 背景：design/51（横向断链）/52（核心板块心理深化）/53（全板块设计-实现脱节）为分析型文档。其优化方向**绝大多数映射到上方已登记 ID**（ORCH-001~004/PEVAL-001/KB-101/PROF-025/WB-001/MEM-101~102/TMATCH-001/STATE-002~003/BILL-*/SCALE-*/AB-*），不重复登记。下表仅登记 design/52 衍生的**真正新增**项，**2026-07-28 项目负责人全部确认**，状态统一为 ⏳ 待实施（未开发）。总前提：“双世界架构”（世界A线上单 prompt vs 世界B 孤儿 Agent 编排）——见 design/52 〇。**DEC-CBT 重新决策：删除世界 B**（项目负责人 2026-07-29，推翻原「路径1激活」）——世界B 整链死代码、与 SSE 流式冲突、无接线价值，fix-02 删除，线上保留世界A 单 prompt 主线。

| 任务ID | 阶段任务 | 优先级 | 来源设计 | 依赖 | 状态 |
|--------|----------|--------|----------|------|------|
| DEC-CBT | 双世界编排收敛决策——**✅ 重新决策：删除世界 B（项目负责人 2026-07-29）**，推翻原「路径1激活」；世界B（ConversationOrchestrator+7 Agent+CbtStateMachine+ConversationStateManager）整链零调用死代码，无接线价值且与 SSE 流式体验冲突；线上保留世界A（PromptOrchestrationService 单 prompt 主线） | P0 决策 | design/52 〇/一/四；design/13 改写 | 无（最先） | ✅ 已决策删除（2026-07-29），fix-02 执行删除 |
| RISK-201 | RED 硬短路跳过 LLM，复用 CrisisResources（**儿童安全红线级，可独立立即做**） | **P0 安全最高** | design/52 二 | 无 | ✅ 已完成（2026-07-28）：ConversationServiceImpl 4.2 段 RED 硬短路 + 分年级预审核文案 + 安全响应模式，见 design/04 §18.2 落地记录 |
| RISK-202 | M2 语义风险分类（SAF_001）上线补隐性表达 | P0 安全 | design/52 二 | DEC-CBT（已决） | ✅ 已完成（2026-07-28）：SemanticRiskClassifier 非流式前置调用（800ms 门禁可配）+ 主线 1.6 段只升不降 + SafetyAgent 委托复用，见 design/04 §18.3 落地记录 |
| RISK-203 | RiskScoreCalculator + C-SSRS 儿童分级（落地 04 §十） | P1 | design/52 二 | RISK-202 | ✅ 已完成（2026-07-28） |
| RISK-204 | TrendAnalyzer 纵向趋势（汇入 BL-08 通道，合并 VCL-003/MEM-103） | P2 | design/52 二 | — | ✅ 已完成（2026-07-28）：SessionEndAnalyticsService+LongTermMemoryService 持久化 attention 信号到 risk_events（source_type=attention, risk_level=YELLOW），复用 BL-08 通道 |
| SAFE-201 | 保密边界儿童化告知话术（接 design/22，落到对话首触点） | P0 安全 | design/52 三 | 无 | ✅ 已完成（2026-07-28）：ConfidentialityNotice 分年级话术 + createSession 注入 + turn=0 审计落库，见 design/14 §12.3 落地记录 |
| SAFE-202 | Layer2 高敏场景前置化/触发关注 | P1 | design/52 三 | 无 | ✅ 已完成（2026-07-28） |
| SAFE-203 | 危机热线多租户可配置（去硬编码） | P1 | design/52 三 | 无 | ✅ 已完成（2026-07-28） |
| SAFE-204 | 姓名/地址脱敏扩展 | P2 | design/52 三 | 无 | ✅ 已完成（2026-07-28）：PiiDesensitizer 扩展百家姓词典+上下文句式姓名正则+地址三层正则，maskName/maskAddress 方法，26 用例全绿 |
| CBT-201 | CBT 阶段标记结构化输出+落库供评估（接 45） | P1 | design/52 一 | DEC-CBT（已决） | ✅ 已完成（2026-07-28，CbtStageRouter） |
| CBT-202 | 年龄分层 CBT 技能路由（低龄行为激活） | P1 | design/52 一 | CBT-201 | ✅ 已完成（2026-07-28，CbtStageRouter AgeStrategy） |
| EMP-201 | 共情“命名-确认-容纳”评估维度（接 45） | P1 | design/52 四 | PEVAL-001 | ✅ 已完成（2026-07-28，EmpathyStructureEvaluator 三段式+反模式检测） |
| ALLY-201 | 连续性开场（记忆回注生成续接话术） | P1 | design/52 五 | MEM-102 | ✅ 已完成（2026-07-28，AllianceEnhancer） |
| ALLY-202 | 收束“巩固-希望-桥接”结构化 | P1 | design/52 五 | PEVAL-001 | ✅ 已完成（2026-07-28，AllianceEnhancer） |
| ALLY-203 | 中断-回归照护信号（汇入 BL-08） | P2 | design/52 五 | — | ✅ 已完成（2026-07-28，AllianceEnhancer） |

> 量表决策（项目负责人 2026-07-28）：**免费量表 PHQ-A/GAD-7 先行**（与 SCALE-001 一致）；开发可先实现，**施测接线上线前须项目负责人再决策**（未成年人测评合规门禁，见 SCALE-001/002 上线门禁备注）。

> design/53 补充：其 P0~P2 优化方向均映射到上表或已登记 ID，未引入新 ID；核心贡献是**四态判定法**与态③“已建未接线”资产盘点（世界B编排/ConversationStateManager/evaluateSessionAsync/buildRagContext 均零调用），提示“接线性价比远高于重写”。design/51 BL-01~BL-08 断链均已在上方 ORCH/PEVAL/KB/MEM/VCL/TMATCH 各行映射。

### 远期散项（已在既有分区登记，此处汇总排序）

| 任务ID | 任务 | 来源分区 | 状态 |
|--------|------|----------|------|
| AI-007 | 语音情感分析 SER（emotion2vec+，风险辅助信号） | 十七·AI 对话质量 | ✅ 已完成（2026-08-05 状态确认，见 §十七/§二十三 VCL 系列） |
| COMP-007 | 年度合规审计报送（未保条例 §37，流程性） | 十七·安全合规 / 十八 | 🔒 冻结（frozen/60，同 AUTH-033 合并） |
| COMP-008 | WebAuthn 设备认证（可选，不采集生物数据） | 十七·安全合规 | 🔒 冻结（2026-08-05 纳入冻结规划） |
| TEST-006 | 前后端契约测试（OpenAPI + mock 校验） | 十七·工程质量 | ✅ 已完成（2026-08-05，DOC-058，见 §五 TEST-006） |
| DATA-005 | 研究数据脱敏导出（IRB 兼容） | 十七·数据智能 | 🔒 冻结（2026-07-28 方案冻结 frozen/62） |
| UX-003 | 多语言支持（繁体/英文） | 十七·用户体验 | 🔒 冻结（2026-08-05 纳入冻结规划） |
| UX-004 | 无障碍增强（WCAG 2.1 AA） | 十七·用户体验 | 🔒 冻结（2026-08-05 纳入冻结规划） |

> 说明：
> 1. 本表为**排序视图**，不改变既有分区中各主任务的“📝 设计完成，待实施”标记；开发启动时以本表 P0→P1→P2→远期 顺序推进。
> 2. **依赖约束**：ORCH-* 依赖 design/29 年级接通（已完成 P0）；STATE-*（无状态化）是 DEP-012（滚动发布）的强前置——未完成无状态化不得开多副本滚动；SCALE-003 受版权门禁、PARENT-WX 受企业认证门禁、DBAD-004 属数据迁移红线。
> 3. 本次仅登记任务与排序，**未进行任何开发、未做 git 提交**。

---

## 二十四、设计深化总追踪表（2026-07-28，逐篇 triage）

> 背景：项目负责人要求以 `design/` 全部 55 篇为清单，逐篇结合代码现状 + 业界最佳实践 + 目标用户（小学生）+ 落地场景，全面深化设计、补衔接、清「虚假设计未落地」，**本次不写代码，只做设计提升与任务定级**。本表是 triage 单一视图；具体开发任务仍归 §二十三 backlog。
> 责任人约定：**决策/合规/监管红线 → 项目负责人（AI 只提供信息不决策）；法务条款 → 法务；设计深化/文档编辑 → Agent**。
> 现状评级：🟢 近期已深化（34-53 系列，作为本轮基准/仅维护对齐）｜🟡 待深化（基础文档，缺口/断链明确）｜🔵 维护对齐（随批次微调）。
> 深化优先级判据同 §二十三：**安全/合规 > 对话产品力 > 教师效率 > 学生体验 > 商业化 > 规模化架构**。

**深化批次划分（执行顺序）：**
- **P0 深化**（对话治疗与安全核心，DEC-CBT 双世界落地锚）：02 / 03 / 04 / 13 / 14（+44 关联对齐）
- **P1 深化**（对话产品力 / 画像记忆 / 语音交互 / 接口流程 / 合规）：05 / 10 / 15 / 16 / 18 / 20 / 22 / 23 / 27 / 28 / 29 / 54 / 55（+34 施测门禁）
- **P2 深化**（平台运营 / 架构部署 / 商业化 / 基础文档）：01 / 06 / 07 / 08 / 09 / 11 / 12 / 17 / 19 / 21 / 24 / 25 / 26 / 30 / 31 / 32 / 33
- **🟢 维护批次**（34-53 近期专题）：随对应上游批次微调，不单独深化

| 编号 | 文档 | 现状 | 深化重点（缺口 / 衔接 / 虚假未落地） | 优先级 | 责任人 | 状态 |
|------|------|------|--------------------------------------|--------|--------|------|
| 01 | 产品架构图 | 🟡 | 补双世界架构现状（世界A线上单prompt / 世界B未接线）；Agent 协同图对齐 DEC-CBT 决策；数据流补画像/记忆/语音回注汇聚点 | P2 | Agent | ✅ 已深化（§9，2026-07-28，愿景 Agent 层多为等价实现；三条回注环已补；测评倒挂已登记） |
| 02 | Prompt 体系设计 | 🟡 | 与 44/45 编排对齐（静态拼接→先算策略再拼）；情绪门控/合规裁决入组装链；补版本治理引用 | **P0** | Agent | ✅ 已深化（§19，2026-07-28） |
| 03 | CBT 对话流程树 | 🟡 | 标注 CbtStateMachine 属世界B未接线；容纳之窗情绪门控（CRISIS/激活态禁认知重构）；年龄分层 CBT 技能路由；阶段标记结构化落库 | **P0** | Agent | ✅ 已深化（§十一，2026-07-28） |
| 04 | 风险识别规则库 | 🟡 | RED 硬短路跳过 LLM（现状仅留痕不短路）；M2 语义分类补隐性表达；RiskScoreCalculator+C-SSRS 儿童分级；纵向趋势通道 | **P0** | Agent | ✅ 已深化（§十八，2026-07-28） |
| 05 | 老师后台设计 | 🔵 | 与 35 改版对齐（Today View / 预警工作流状态机 / 降噪），正文补状态机，避免与 35 重复叙述 | P1 | Agent | ✅ 已深化（§20，2026-07-28） |
| 06 | 数据库结构设计 | 🟡 | 汇总新增表 DDL：画像元数据(provenance/confidence/decay)、量表 jsonb、分层记忆、voice_emotion_trend、prompt_eval_result、计费；向量索引策略 | P2 | Agent | ✅ 已深化（§10，2026-07-28，待实施 DDL 单一登记处已建；HNSW 统一策略；DDL 执行前须项目负责人确认） |
| 07 | SaaS 多学校隔离 | 🔵 | ✅ 已深化（§11，2026-07-28，**架构级偏差：实际为行级隔离非 Schema 级**，路线 A 已定稿；fix-06 已落地行级 TenantLineInnerInterceptor（策略 B）+ ParentAuthService 去硬编码，fail-fast 待收紧；热线配置 SAFE-203 已补） | P2 | Agent | ✅ 已深化 |
| 08 | MVP 最小可行版本 | 🔵 | ✅ 已深化（§十，2026-07-28，M4/M5 边界已定待确认；人脸识别撤销；测评滞后为风险项） | P2 | 项目负责人+Agent | ✅ 已深化 |
| 09 | 商业模式与采购 | 🔵 | ✅ 已深化（§10，2026-07-28，**客户画像错位：中学→小学主打待确认**；基础版筛查能力未落地不得先行承诺） | P2 | 项目负责人 | ✅ 已深化 |
| 10 | 政策与合规风险 | 🟡 | 补未成年人测评合规门禁(量表施测)、生成式AI 备案、语音本地处理表述诚实性；合规硬约束→任务映射 | P1 | 项目负责人+法务 | ✅ 已深化（§10，2026-07-28，三项待项目负责人确认） |
| 11 | 竞品深度分析 | 🔵 | ✅ 已深化（§9，2026-07-28，Woebot 停运/Wysa LLM 化已更新；差异化重定位=小学真空带+家校闭环+安全工程化；§2 旧表禁用于对外物料） | P2 | Agent | ✅ 已深化 |
| 12 | 技术架构 | 🔵 | 补双世界编排收敛后目标架构；Spring AI Advisor 链现状 vs 目标 | P2 | Agent | ✅ 已深化（§14，2026-07-28，架构事实=Java单体+2 Python边车；Advisor 链定稿：Service 层显式管线为正式路线；网关以 Nginx 为准） |
| 13 | Agent 工作流 | 🟡 | **DEC-CBT 落地锚文档**：显式标注 7 Agent(世界B)已实现零调用；接线方案(SSE 流式兼容：分诊非流式前置+回复流式)、延迟/成本评估、与 44 ORCH 收敛 | **P0** | Agent | ✅ 已深化（§十三，2026-07-28） |
| 14 | 儿童安全对话规范 | 🟡 | Layer2 从「仅留痕」→召回改写；保密边界儿童化告知话术落首触点(SAFE-201)；热线配置化去硬编码 | **P0** | Agent | ✅ 已深化（§十二，2026-07-28） |
| 15 | 心理知识库建设 | 🔵 | 与 49 深化对齐（内容生产/审核工作流/RAG 接主线/RRF）；正文标注未实现项已由 49 承接 | P1 | Agent | ✅ 已深化（§12，2026-07-28） |
| 16 | API 接口设计 | 🟡 | 补新增端点：量表施测/工具箱/编排内部API/画像元数据/记忆；错误码补全；WebSocket 广播(40) | P1 | Agent | ✅ 已深化（§12，2026-07-28，含错误码冲突修复方案） |
| 17 | 前端架构设计 | 🔵 | 补代码分割(42)、离线缓存(36)、全感官交互(55)组件；状态管理对齐 | P2 | Agent | ✅ 已深化（§10，2026-07-28，PWA/代码分割/全感官组件均已落地；学生端 sessionStorage 策略定稿采纳；Zustand/React Query 不引入定阈值） |
| 18 | Prompt 模板库 | 🟡 | 补全 EMO-001 情绪模板；与 45 模板矩阵/红队护栏对齐；Advisor 链组装顺序更新(编排后) | P1 | Agent | ✅ 已深化（§16，2026-07-28） |
| 19 | 界面详细设计 | 🔵 | 补波波宠物四态(27)、工具箱(36)、量表施测 UX(34)、教师工作台(35)界面规格 | P2 | Agent | ✅ 已深化（§9，2026-07-28，教师端单页面板式定稿；个案/预约/量表 UX ⬜ 归口既有任务；预警等级标记统一以 04 为准；§8.4 性别配色降为默认建议） |
| 20 | 端到端流程设计 | 🟡 | 时序图更新为编排后(分诊→策略→回复流式)；补量表施测/工具箱/连续性开场流程；危机短路时序 | P1 | Agent | ✅ 已深化（§10，2026-07-28） |
| 21 | 认证与试用准入 | 🔵 | 4 决策已定(决策#13)正文回填；与 24 认证优化去重 | P2 | 项目负责人+Agent | ✅ 已深化（§十一，2026-07-28，P0/P1 全落地含 WebSocket/PIN/改密；permitAll 兜底收紧列 P2；与 24 职责边界定稿；Schema 表述随 07 改写） |
| 22 | 告知同意条款 | 🔵 | 补量表测评同意项、语音本地处理表述；待法务审定（合规红线，不替决策） | P1 | 项目负责人+法务 | ✅ 已深化（§六，2026-07-28，量表/语音条款缺口已标注待法务审定） |
| 23 | 学生心理画像设计 | 🟡 | 与 46 闭环对齐：字段加 provenance/confidence/decay；画像→StrategyProfile 决策接线；效果回收自校准 | P1 | Agent | ✅ 已深化（§9，2026-07-28） |
| 24 | 身份认证优化方案 | 🔵 | 与 21 去重；PIN/锁定/监护人同意落地状态标注 | P2 | 项目负责人+Agent | ✅ 已深化（§七，2026-07-28，三阶段大面积落地；家长登录改道手机号+密码定稿；parent_bindings DDL 冻结；密码复杂度/企微配置列 P2） |
| 25 | 产品功能说明 | 🔵 | v2.0 已补，随功能深化同步；面向学校/家长表述核对 | P2 | Agent | ✅ 已深化（§十，2026-07-28，修正 Schema 隔离/密码策略两处超前承诺；对外禁用物理隔离表述；测试账号商用前删除归 32） |
| 26 | 家长端 H5 与小程序 | 🔵 | 与 43 小程序化对齐、修正 Taro 表述；周报/同意管理已实现核对 | P2 | Agent | ✅ 已深化（§9，2026-07-28，家庭码双模式定稿采纳实态；parent_bindings 随 24 冻结；§4/§6 重写列 P3） |
| 27 | 波波品牌与宠物交互 | 🔵 | 与 37 情感化TTS/动效三方同源对齐；表情状态机引用；与 55 全感官去重 | P1 | Agent | ✅ 已深化（§十，2026-07-28，实现领先于文档：五态+实时转写已登记） |
| 28 | 语音唤醒与冷场引导 | 🔵 | 冷场决策(NudgeDecisionModel)已生效核对；与 47/48 语音闭环对齐；唤醒授权措辞（合规） | P1 | 项目负责人+Agent | ✅ 已深化（§十二，2026-07-28，三功能全部落地 🟩，xiaotaiyang 已修复；授权措辞+唤醒词入待确认清单） |
| 29 | 学生画像与年龄适配 | 🔵 | 核心竞争力（近期）：与 46 画像闭环、44 编排 personality 层衔接 | P1 | Agent | ✅ 已深化（§十，2026-07-28，实现领先于文档：五断裂点已全部修复 🟩） |
| 30 | 产品全景优化规划 | 🔵 | 路线图纳入 DEC-CBT 落地 + 本设计深化批次；Sprint 节奏对齐 | P2 | 项目负责人+Agent | ✅ 已深化（§十七，2026-07-28，Sprint A-E 已被超越不再按表执行；上线门禁=量表合规+RAG 空库；BIZ-001 挂起待 07） |
| 31 | 等保二级差距评估 | 🔵 | 合规路径随部署推进（非开发） | P2 | 项目负责人 | ✅ 代码侧差距全部修复（2026-07-29）：fix-03 加密接线 / fix-07 prod profile 激活 / fix-08 TLS+wss+origin 收敛 / fix-10 CI 门禁修真 / SecurityConfig anyRequest().authenticated() 收紧（commit 701a3a0，白名单仅 auth 入口/wecom/guardian-consent confirm/parent/health/ws，教师端点已核实全落 /teacher/**+/alerts/** 匹配器）；剩余为运维/文档项（云安全组审计、异地备份、WAF、管理制度 3 份），项目负责人牵头 |
| 32 | 商用发布前置待办 | 🔵 | 补量表施测合规门禁项；与本追踪表联动 | P1 | 项目负责人 | 🔒 冻结（frozen/60 商用发布合规与备案专题关联文档，2026-08-05） |
| 33 | 系统测试培训手册 | 🔵 | 编排/量表/工具箱上线后补测试点 | P2 | Agent | ✅ 已完成（2026-08-05 标注；DOC-031 手册已产出，测试点随上线批次维护） |
| 34 | 心理量表数字化 | 🟢 | 近期已深化；施测接线**上线门禁**决策已冻结跟踪（frozen/59） | P1 | 项目负责人+Agent | 🟢 维护 |
| 35 | 教师端工作台改版 | 🟢 | 近期已深化；随 05 对齐维护 | P1 | Agent | 🟢 维护 |
| 36 | 心理工具箱与离线缓存 | 🟢 | 近期已深化；随 17/19 对齐维护 | P1 | Agent | 🟢 维护 |
| 37 | 情感化TTS与动效 | 🟢 | 近期已深化；随 27/48/55 对齐维护 | P1 | Agent | 🟢 维护 |
| 38 | 计费配额与运营后台 | 🟢 | 近期已深化；随 09 对齐维护 | P2 | Agent | 🟢 维护 |
| 39 | 画像效果量化与A/B | 🟢 | 近期已深化；维护 | P2 | Agent | 🟢 维护 |
| 40 | 水平扩展与无状态化 | 🟢 | 近期已深化（架构远期）；随 07/42 维护 | P2 | Agent | 🟢 维护 |
| 41 | 信创数据库适配 | 🟢 | 近期已深化（远期）；维护 | P2 | 项目负责人+Agent | 🟢 维护 |
| 42 | 部署架构升级 | 🟢 | 近期已深化（远期）；维护 | P2 | Agent | 🟢 维护 |
| 43 | 家长端小程序化 | 🟢 | 近期已深化（远期）；随 26 维护 | P2 | Agent | 🟢 维护 |
| 44 | 个性化提示词动态编排引擎 | 🟢 | 编排核心；DEC-CBT 世界B收敛对齐（ORCH 策略层并入世界B链） | **P0 关联** | Agent | 🟢 维护 |
| 45 | 提示词工程体系深化 | 🟢 | 近期已深化；随 02/18 维护 | P1 | Agent | 🟢 维护（G-1 落地 P1：模板矩阵/红队门禁/三门禁审批留痕，2026-07-28） |
| 46 | 学生画像自动化迭代闭环 | 🟢 | 近期已深化；随 23/29 维护 | P1 | Agent | 🟢 维护 |
| 47 | 语音情感分析数据闭环 | 🟢 | 近期已深化；与 54 去重对齐 | P1 | Agent | 🟢 维护 |
| 48 | 多音色音调自适应匹配 | 🟢 | 近期已深化；随 37 维护 | P1 | Agent | 🟢 维护 |
| 49 | 心理知识库建设深化 | 🟢 | 近期已深化；与 15 对齐 | P1 | Agent | 🟢 维护（G-2 落地运营侧采编工作流：EditorialWorkflowService 四动作编排+缺口报表+editorial 端点，2026-07-28） |
| 50 | 长期记忆增强系统 | 🟢 | 近期已深化；维护 | P1 | Agent | 🟢 维护 |
| 51 | 横向断链分析 | 🟢 | 分析型，本轮横向基准；维护 | 基准 | Agent | 🟢 维护 |
| 52 | 核心功能板块心理深化 | 🟢 | 分析型，DEC-CBT 已决策；P0 深化直接落 02/03/04/13/14 | 基准 | Agent | 🟢 维护 |
| 53 | 全板块设计实现脱节 | 🟢 | 分析型，四态判定基准；维护 | 基准 | Agent | 🟢 维护 |
| 54 | 语音情感分析设计方案 | 🟡 | 新迁入(原docs/16)：与 47 去重合并——明确 54=基础分类方案、47=闭环增强；风险辅助信号定位 | P1 | Agent | ✅ 已深化（§10，2026-07-28，核心链路已落地 🟩，SenseVoice+emotion2vec 定稿选型已登记） |
| 55 | 学生端全感官交互设计方案 | 🟡 | 新迁入(原docs/17)：与 37/27 去重；视觉主题系统落地状态核对 | P1 | Agent | ✅ 已深化（§十，2026-07-28，主体已落地 🟩：三主题+TTS链路+情绪映射；音色路线偏差已定稿登记） |

> 说明：
> 1. 本表为 triage 单一视图，`⬜ 待深化` = 本轮需编辑正文，`🟢 维护` = 近期已深化仅随批次微调；深化产生的新开发任务并入 §二十三 对应 ID，不在此重复登记。
> 2. **虚假设计未落地重点**（承 51-53）：世界B Agent 编排 / ConversationStateManager / evaluateSessionAsync / buildRagContext / 语言模板路由均「已建零调用」——深化时须在对应文档（13/03/04/40/49/29）显式标注「已实现未接线」，避免误读为已生效。
> 3. 本次仅深化设计与定级，**未进行任何开发、未做 git 提交**。

## 二十五、配置统一纳管（design/57）

> 背景：配置分散于环境变量、application.yml、Python 硬编码、前端 TypeScript 四处，存在前后端阈值不同步、TTS 音色矩阵改参数需改代码发版、引导脚本运营不可调等痛点。本专题统一纳管，实现“改配置不改代码”。
> 设计文档：`design/57_配置统一纳管设计.md`（2026-08-01 创建，2026-07-28 v2 更新）
> v2 更新要点：对齐 TTS v4 方言重构（native/instruct 双模式）、ASR-SER 解耦、声纹 remote 模式、TTS 模型 v3-flash、Dockerfile 影响分析

| 任务ID | 任务描述 | 优先级 | 状态 | 备注 |
|--------|----------|--------|------|------|
| CFG-001 | **M1 后端 API**：application.yml 新增 `mindsafe.system-config` 节点（voiceprint/wakeWord/tts/guideScripts）+ 新增 SystemConfigController（GET /api/v1/system/config，permitAll，Cache-Control 5min） | P0 | ✅ 已完成 | design/57 M1①②；TDD 7 个测试全绿 |
| CFG-002 | **M1 前端注入**：新建 `config/remote.ts`（initRemoteConfig + getConfigValue）+ main.tsx 启动加载（3s AbortController 超时静默降级）+ Security 白名单 | P0 | ✅ 已完成 | design/57 M1③；12 个测试全绿 |
| CFG-003 | **M1 声纹阈值统一管控**：useVoiceprint.ts 改从 getConfigValue() 读取 local 阈值（0.70），保留 voiceprint.ts 为 fallback；引导脚本改从远程读取 | P0 | ✅ 已完成 | design/57 M1④；影响 VoiceLoginOverlay + voiceprintStore；578 个前端测试全绿 |
| CFG-004 | **M2 TTS 配置外置**：新建 `tts-service/config.yaml`（7 音色 + 8 方言 native/instruct + 10 情感 + native_dialect_voices）+ app.py 加载改造（保留硬编码 fallback） | P1 | ✅ 已完成 | design/57 M2①②；11 个配置测试全绿 |
| CFG-005 | **M2 部署链路**：Dockerfile 增加 `COPY config.yaml` + docker-compose 透传 DASHSCOPE_TTS_MODEL + .env.example 补变量 | P1 | ✅ 已完成 | design/57 M2③④ |
| CFG-006 | **M2 验证**：35 个 Python TTS 测试全绿（test_app 24 + test_config 11） | P1 | ✅ 已完成 | design/57 M2⑤ |
| CFG-007 | 设备信息与状态页（toB/toC 双视图） | P1 | 前端 | ✅ 已实施（2026-08-10：toB 详情 Drawer 5146414 + toC toc-devices 家庭视图 c71b3df；双视图完成） |
| CFG-008 | 管理台配置页（挂 doing/83 M13） | P1 | 前后端 | ✅ 已实施（2026-08-10：teacher-web DeviceManagement 5146414 + admin-web M13 DevicePage/平台域 4 端点 203c4d5；CFG-008 全量完成） |

---

## 二十六、审计缺口登记（design/13 + design/20 篇审计，2026-07-28）

> 背景：13/20 两篇深度审计（设计完善度/代码达标度/测试覆盖三维度）修复完成后，遗留 3 项功能/测试缺口 + 2 项历史对标审计残留项，按优先级登记如下。优先级判据同 §二十三：**安全/合规 > 对话产品力 > 教师效率 > 学生体验 > 商业化 > 规模化架构**。**2026-08-05 统一定级：未冻结缺口一律 P2 级待办**（TEST-007 / UX-006；DOC-051 同日作废）；ESC-001（frozen/58）、TEST-008（frozen/59）维持冻结跟踪。

| 任务ID | 任务描述 | 优先级 | 来源 | 状态 | 备注 |
|--------|----------|--------|------|------|------|
| ESC-001 | **/escalate 转人工端点 + 学生端 safety_mode 交互**：学生主动求助（"我想找老师"）触发升级端点（写 risk_event + 通知教师 + 会话置 escalated）+ 前端安全模式界面（热线/找老师入口）。当前仅系统侧 RED 自动升级（RISK-201），学生**主动**求助通道缺失 | **P0 安全**（危机兜底通道） | design/20 §10.1 F-03 / §10.2 升级时序（文档标 ⬜ 属实）；**专题设计见 frozen/58** | 🔒 冻结（远期任务规划，2026-07-28 项目负责人定级；设计文档已产出并移入 frozen/，解冻实施前须确认） | 与 M2-006（红色风险教师接管，✅ 已完成）互补：M2-006 为系统自动升级，本项为主动求助入口 |
| TEST-007 | TeacherService 测试覆盖 33.2% → ≥80%（属教师管理域） | P2 | design/05 责任范围 | ✅ 已完成（2026-08-05） | 行覆盖率 100%（0/439 行未覆盖）、分支 87.7%、方法 98%，净新增 3 用例（TeacherStatsPerformanceTest +2 / TeacherAlertWorkflowTest +1，共 19 个新断言） |
| TEST-008 | 量表发放/答题/结果流程（Service+Controller）补齐——评分引擎（AssessmentScoringEngine/PHQ-A·GAD-7/RecurrenceCalculator）已完备 | —（不单独排期） | design/20 §10.1 F-06 | 🔒 冻结（frozen/59 量表施测接线专题） | **与 SCALE-001/002 施测接线同一门禁**（未成年人测评合规），解冻后随 frozen/59 §4.2 实施，不重复立项 |
| DOC-051 | QuickStart 快速启动指南（新人 5 分钟跑通：docker compose up + 前端 dev） | P2 | 全代码库对标审计 P2-6 | ⛔ 作废（2026-08-05 项目负责人指示） | 残留项核实：CONTRIBUTING/QUICKSTART 均不存在 |
| UX-006 | ChatRoom.tsx 拆分（827 行 → useSseStream / useChatSession hooks 抽离） | P2 | 全代码库对标审计 P2-3 | ✅ 已完成（2026-08-05） | ChatRoom 877→714 行，SSE 传输（useSseStream，10 用例）+ 会话编排（useChatSession，14 用例）抽离，行为等价由 ChatRoom.test.tsx 34 用例 + 新 hooks 24 用例保证，student-h5 全量 685 用例绿 + tsc 干净 |

> 说明：
> 1. 上一轮全代码库对标审计（"明天上线 1 所试点校"标准）其余 P1/P2 项已核实**均已修复**：ErrorBoundary 三端 ✅ / db-backup 定时容器 ✅ / api.ts 类型化（0 处 any）✅ / DEPLOY-GUIDE §十监控启动说明 ✅ / application.yml DEBUG→INFO ✅ / nginx client_max_body_size ✅ / parent-h5 vitest ✅ / ConversationServiceImpl 813→826 行（**2026-08-05 深度审计实测修正：初版记 777 行失实**；改善中，随迭代继续拆分，拆分任务见 ARCH-001 his/61 与 ARCH-010 his/70）。
> 2. 本次仅登记任务与排序，**未进行任何开发、未做 git 提交**。

---

_本表由 Agent 维护，每次任务变更时更新。_

---

## 二十七、深度审计过度设计待议项（2026-08-04 登记 → 2026-08-05 全量议决）

> 背景：四路独立深度审计（后端/前端/部署/设计一致性）发现多项「为解决问题不断叠加设计导致复杂度失控」的过度设计。按项目负责人决策，**全部登记为待议项，反复讨论后再定处置**（保留/简化/删除），本批次不实施。
> 议决机制：后续每轮讨论会逐项评估——证据（是否有真实数据支撑参数）> 简化收益 > 拆除成本；待议期间维持现状运行。
> **2026-08-05 全量议决完成**：14 项逐项经代码证据核验，裁决为 ✅ 维持（8）/ 🟩 并入 O 专题（3：OD-004→S2、OD-009→S5、OD-014→S4-1）/ ✅ 已解决（2：OD-012/013）/ ✅ 已议决（1：OD-007，真冗余，保留 backup.sh 移除容器，2026-08-05 项目负责人拍板）。裁决详情与证据锚点见 `design/doing/58_O专题_过度设计收敛_方案与SPEC.md` §2.7；并入项随 O 专题 M2/M4/M6 统一实施，OD-007 实施随统一批次登记。
> **2026-08-05 实施完成（DOC-057）**：O 专题 M1-M6 全部落地（S1 合并双 LLM 提炼 / S2 删 ProfileMergeGate 死分支 / S3 前端 API 合并 / S4 配置双源占位符派生 / S5 删 prepare-funasr 版本比较 / OD-007 移除 db-backup 容器）。全量回归 1529 用例全绿（后端 734 / student-h5 685 / teacher-web 34 / parent-h5 23 / scripts 53），文档同步见 doing/58 §11 实施记录。🟩 并入项与 OD-007 状态列同步更新为 ✅ 已实施。

| 任务ID | 待议项 | 现状 | 复杂度症状 | 候选方向 | 状态 | 议决（2026-08-05） |
|--------|--------|------|-----------|----------|------|------|
| OD-001 | **声纹双模式（local WASM + remote）** | 前端 WeSpeaker WASM + 服务端 256 维比对两套并存，阈值前后端各一份（0.70/0.55） | 双链路维护成本×2；阈值双源已自认缺乏统一管控 | 只保留 remote 模式，删前端 WASM 链路，收敛单一权威阈值 | 🟡 待议 | ✅ 维持：否决删 local（BEACON 决策 #22：生物数据不出设备）；阈值随 O 专题 S4-1 收敛（已实施：全链 0.70 单值，2026-08-08 台账修正） |
| OD-002 | **通知链路五层叠加** | WebSocket 推送 + DB 通知 + WeCom 运维告警 + SMS + SLA 扫描器，职责交错 | SLA 超时只告运维不告教师；各层无对账 | 简化为 risk_events 落库 → outbox → 教师 WS + 超时升级三层 | 🟡 待议 | ✅ 维持：描述失真（实测即三层目标态，notify_status 即对账；SMS 属监护人链路） |
| OD-003 | **发布三门禁运行时常驻** | 红队护栏 14 条 + 人工复核 + eval 分数门禁在 TemplateMatrixRegistry 运行时承载 | 门禁结果不影响线上行为属仪式性代码 | 移到 CI/CD 脚本，运行时只留读取 | 🟡 待议 | ✅ 维持：fail-closed 真实拦截（activateVersion 失败拒绝激活 + audit_logs，唯一入口） |
| OD-004 | **画像合并门控参数缺实证** | ProfileMergeGate EMA/衰减/冲突三策略 + 0.4 冲突阈值 + 60 天半衰期 | 小样本无实证依据，参数拍脑袋 | 先简单加权平均，待真实数据回流再复杂化 | ✅ 已实施（S2，2026-08-05） | 🟩 并入 O 专题 S2：删 applyDecay/isExpired 死分支；参数（0.4/EMA）不改待数据回流 |
| OD-005 | **双层输出安全审查** | OutputContentFilter（规则）+ OutputReviewService（LLM 复审）职责重叠 | 每次对话多一次 LLM 往返 | 合并单一审查管线 | 🟡 待议 | ✅ 维持：规则抓已知词 + LLM 抓语义变体 = 儿童安全纵深防御；可选低优先：按风险等级抽样复审 |
| OD-006 | **手工 eq(tenantId) 与拦截器双写** | 24 处 .last() 裸 SQL 面靠人肉保证 + TenantLineInnerInterceptor | 拦截器未覆盖面无 fail-fast | 只保留拦截器 + fail-fast，手工 eq 收敛为豁免清单 | 🟡 待议 | ✅ 维持：描述失真（.last() 为 LIMIT 分页非裸 SQL，手工条件为拦截器外显式兜底） |
| OD-007 | **备份双轨** | db-backup 容器每 24h pg_dump + backup.sh 宿主机 cron 同写 daily/ | 无互斥无协调，纯重复 | 二选一作为唯一事实源 | ✅ 已实施（2026-08-05） | ✅ 已议决（2026-08-05）：确认真冗余；按建议保留 backup.sh（周/月分层+恢复演练+生产在用），移除 db-backup 容器；实施随 O 专题批次完成（compose 删 db-backup 服务，备份统一走 backup.sh/restore.sh） |
| OD-008 | **上帝类拆分** | TeacherService 748 行 / ConversationServiceImpl 787 行 / AuthController 475 行 | 职责跨域，新增需求加速腐化 | 按域拆分（统计/预警/个案/报表） | 🟡 待议（随迭代渐进，不一次重构） | ✅ 维持渐进：C3 拆分模式已建（TeacherQualityService 抽出），触碰时按域拆 |
| OD-009 | **prepare-funasr.sh manifest 版本管理** | EXPECTED_MODELS 全 pin "master"，python3 JSON 解析替代 jq | 版本比较恒真，复杂绕远 | 简化或删版本比较 | ✅ 已实施（S5，2026-08-05） | 🟩 并入 O 专题 S5：删恒真比较，保留模型存在性/加载校验（fail-fast） |
| OD-010 | **TTS 音色×方言×情感矩阵收敛** | 7 音色 × 8 方言 × 10 情感，但仅 1 emotion_capable + 1 dialect_capable | 矩阵 90% 死配置；persona_gender 恒传 female | 按实际能力裁剪矩阵，死配置清理 | 🟡 待议（与 design/56 对齐） | ✅ 维持：CFG-004 声明式能力文档，运行时按 capable 分支消费无死代码；裁剪失扩展性 |
| OD-011 | **init-school.sh 三重保险** | ON CONFLICT 幂等 + 随机密码 + must_change_password | 一次性运维脚本过度防御 | 简化保留幂等即可 | 🟡 待议 | ✅ 维持：随机密码 + 强制改密 = 弱口令安全基线（同 R-04）；幂等面向学校现场重复执行 |
| OD-012 | **tts 离线 wheels 强绑定 --no-index** | 新增依赖忘记 refresh-wheels.sh 构建即失败 | 单点人工流程无兜底提示 | 构建失败时给出明确提示或 fallback 源 | 🟡 待议 | ✅ 已解决：fix-13 bd9d215 改 requirements-lite.txt 在线安装，wheels 降级为可选方案 |
| OD-013 | **Grafana 面板先建后补** | LLM 面板有真实指标，TTS 面板无指标即上线（空面板） | 指标缺失补丁未闭环 | 删空面板或补指标（P1-7 已另行处理） | 🟡 待议 | ✅ 已解决（ARCH-009 2026-08-06 修正）：llm-performance.json 的 2 个 TTS 面板（mindsafe_tts_* 未埋点）已删，标题改“MindSafe LLM 性能监控”；TTS 可观测性为已知缺口（指标未埋点），埋点立项后恢复面板为纯增量 |
| OD-014 | **声纹阈值 0.55 双源**（局部关联 OD-001） | 后端 0.55 与前端 0.70 两套参数 | 同一决策两处定义 | 随 OD-001 一并收敛 | ✅ 已实施（S4-1，2026-08-05） | 🟩 并入 O 专题 S4-1：占位符派生收敛双源（0.55/0.70 为两模式实测值，真重复仅后端 0.55 与前端 fallback） |

> 说明：
> 1. 本表于 2026-08-05 完成全量议决（见 §二十七 头部），裁决依据为代码级证据核验（doing/58 §2.7），非照抄登记描述；🟩 并入项随 O 专题统一实施（2026-08-05 全部完成，见 DOC-057），⏳ 待决项维持现状运行。
> 2. 与 OD 相关的紧急修复（声纹 1:N 比对/XFF 伪造等 P0）已另立任务在 §二十八修复，不阻塞本表讨论。
> 3. **DOC-057 登记**（2026-08-05）：O 专题过度设计收敛实施完成闭环登记——S1~S5 + OD-007 全部落地，全量回归 1529 用例全绿（后端 734 / student-h5 685 / teacher-web 34 / parent-h5 23 / scripts 53），实施记录与文档落点见 doing/58 §11、design/04 §8、design/06 §3.3、his/46 §4.2 落地记录、his/50 落地记录。

---

## 二十八、深度审计回填任务总表（2026-08-05）

> 背景：三域并行只读深度审计（2026-08-05，后端 6 模块 + 前端三端 + 工程化/部署/合规，对照 design/01-12 与台账逐项核验）产出 P0×2 / P1×21 / P2 精选问题清单。项目负责人 2026-08-05 指示：**全部纳入计划，每个任务先完善设计与 SPEC**。本表为审计回填任务的优先级排序单一视图，方案与 SPEC 见 his/62~70。
> 优先级判据同 §二十三：**安全/合规 > 对话产品力 > 教师效率 > 学生体验 > 商业化 > 规模化架构**。冻结项（frozen/34~43、58~62、COMP-007/AUTH-033 等）已按审计规则排除不扣分、不在本表。
> 审计修正事实（2026-08-05 即日闭环）：his/61 五处断言修正（风险词典 ≥5 份/情绪集合 6 处/裸 fetch 5 处/mock 18 个/toolboxApi 非空壳）；L834 行数失实修正（777→826 实测）。
> **决策项（2026-07-28 全部闭环）**：D-1 ORCH-006 → 路径 B 删除 ✅；D-6 MEM-103 → 台账修正 3 维 + L207 注释同步 ✅；D-7 MessageSummary → 路径 C 两级摘要（常规 ≤200 字提炼 / L3+ 原文保真，无 schema 变更）✅；D-8 PII → 昵称置换注入（realName→pseudonym，明文不进上下文）✅。决策详情见 his/64、his/67。

| 任务ID | 阶段任务 | 优先级 | 来源审计项 | 方案与SPEC | 依赖 | 状态 |
|--------|----------|--------|-----------|-----------|------|------|
| ARCH-001 | 对话主链路架构深化（C1 编排拆分：PersonalInfoExtractor + PromptAssemblyService + 主题词单一源） | - | 架构审查第 2 轮（improve-codebase-architecture） | his/61 | 无 | ✅ C1 已实施（2026-07-28，TDD：3 组件 32 例；主类 844→758 行、僵尸依赖清零；counseling-service 792 绿）；C2~C5 由 ARCH-003/004/005/006 承接 |
| ARCH-002 | P0 前端缺陷修复（useSilenceNudge 401 刷新 + EmotionSelect localStorage 失败安全） | P0 | P0-1/P0-2 | his/62 | 无 | ✅ 已实施（2026-07-28，TDD 落地，见 his/62） |
| ARCH-007 | 合规与数据安全修复（MessageSummary 两级摘要 + PII 昵称置换 + PIPL 告知链接） | P0 | B-2/B-5/F-5 | his/67 | 无 | ✅ 已实施（2026-07-28，TDD 落地，见 his/67） |
| ARCH-003 | 风险知识单一规则源（RiskKeywordRegistry + EmotionVocabulary + 一致性断言） | P0 安全 | B-3 | his/63 | 无 | ✅ 已实施（TDD 全绿，见 his/63） |
| ARCH-004 | 假功能与死代码清理（ORCH-006 路径 B + 7 处僵尸 API + 台账对齐） | P1 | B-1/B-6/B-7 + P2-1 + OVD-1/3 | his/64 | 无 | ✅ 实施完成（2026-08-06，见 his/64 §8） |
| ARCH-005 | 前端 API/SSE 接缝收敛（SSE 单点 + 5 端点收口 + 契约 23+ + 同意 key 统一） | P1 | F-1/F-2/F-3/F-9 | his/65 | ARCH-002 | ✅ 实施完成（2026-08-06，见 his/65 §8） |
| ARCH-006 | ChatRoom 语音编排抽取（useVoiceInputPipeline + 单例/去重收敛 + 测试黑盒化） | P1 | F-4 + P2-6/7/8 + OVD-5 | his/66 | ARCH-005 | ✅ 已完成（2026-07-28 07:10，全量回归 788 例，见 his/66） |
| ARCH-008 | 教师端/家长端加固（authFetch 统一 + 契约防线 + CSP + token 策略） | P1 | F-6/F-7/F-8 + P2-9/10/12/13 + OVD-6 | his/68 | 无 | ✅ 已完成（2026-08）：authFetch 移植（9 例）+ teacher-web api.ts 6 处改造 / 契约防线清单测试（teacher 38 + parent 9）/ CSP 配置断言 + token 策略文档化 / console.info 归零 + BigScreen 错误态 + 设计 token 对齐（OVD-6 评估） |
| ARCH-009 | 工程化与发布门禁（pytest 入 CI + 覆盖率 80% + 面板台账 + 回滚演练 + 模型自动化 + parent-h5 lint） | P1 | E-1~E-5 + lint | his/69 | 无（CI/CD 改动须授权） | ✅ 已完成（2026-08-06）：E-1 pytest 入 CI / E-2 teacher-web 覆盖率 89.99% + 阈值 80 / E-3 TTS 面板已删 + OD-013 修正 / E-4 V01~V27 清单 + V34+ 强制 down（DEPLOY-GUIDE §九）/ E-5 模型投放自动化（manifest 校验和 + --verify 门禁 + 修复发布缺模型缺陷）/ parent-h5 补 oxlint（存量 2 warning 待分批清理） |
| ARCH-010 | 后端代码质量清理（JSON 统一 + Redis key 租户前缀 + 异常可观测 + 模板路由 + closeSession 下线） | P2 | P2-2/4/5 + B-4 + OVD-2/4 | his/70 | ARCH-003（魔法数引用） | ✅ 已完成（2026-08-06，TDD）：D1 JSON 统一（ObjectMapper 单例 + AliyunSmsService 报文改造）/ D2 Redis key 租户前缀双写迁移 / D3 四路失败 counter（补 memory/evaluation）/ D4 chatProactive 走版本路由 + key 单一源（SYS_001 统一，双表 14 key 一致）/ D5 closeSession 旧接口 TTL 到期下线（API_GONE 410）+ 前端 fallback 删除；后端 1577 用例 + student-h5 787 用例全绿 |

> 说明：
> 1. 本表任务已全部实施完成（2026-07-28 ~ 2026-08-06，各任务状态列见上；ARCH-001 C1 于 2026-07-28 落地，C2~C5 随对应 ARCH 任务承接）；实施顺序：ARCH-002 → ARCH-007 → ARCH-003/004（可并行）→ ARCH-005 → ARCH-006 → ARCH-008/009（可并行）→ ARCH-010，另 ARCH-001 C1 独立完成。
> 2. OD-013（§二十七）「TTS 空面板已删」登记与 llm-performance.json 现状矛盾（仍有 2 个 TTS 面板查不存在的 mindsafe_tts_* 指标），已由 ARCH-009 修复（面板删除 + 台账修正，2026-08-06）；TTS 可观测性缺口登记已知项。
> 3. 审计结论（综合 5.9/10 悲观口径）：**骨架健康、安全扎实、注释诚实，但「设计先行、实现脱节」系统性惯性仍在**——虚化面（ORCH-006/MEM-103/7 处僵尸 API）与前端接缝（SSE/契约/401）是发布就绪最大真实风险；P0 两项 + B-1/B-5 + F-1/F-3 为下一迭代强制回填项。
> 4. 审计全文为会话内交付（未落库）；证据链与逐项评分见深度审计报告（2026-08-05，his/62~70 各文档头部引用对应审计项）。
> 5. **DOC-060 登记**（2026-08-06）：doing/61~70 ARCH-001~010 方案与 SPEC 全部并入主文档——03 §4.1.1（ARCH-001）/§2.7.1（ARCH-002/005）/§2.3.1（ARCH-006）/§2.5.1（ARCH-008）/§3.1·§4.2.1·§5.2.1（ARCH-004/010）、09 §5.5.1·§5.9·§3.12（ARCH-003/010）、05 §1.2·§8.6.1（ARCH-008/009/005）、08 §2.5·§4.1（ARCH-007/008）、02 §7.2.1（ARCH-007）、12 §八（ARCH-007）、04 §5.5（ARCH-009）；十文件归档 design/his/（只读溯源），doing 区清空；DESIGN-OVERVIEW v5.3 §2.3 对照表 +10 行；本表「方案与SPEC」列引用同步改为 his/6X。
> 6. **DOC-061 登记**（2026-08-06）：深度审计问题清单落 doing/71（4 路独立 agent 交叉审计：后端/前端三端/工程化部署/设计一致性），AUD-001~071 编号定稿——P0×4（AUD-001 声纹 verify 跨租户全库比对 + 阈值 0.55 + 90 天凭证；AUD-002 setup-server 目录布局与 cd.yml 断裂；AUD-003 test/prod 容器名冲突无切换；AUD-004 CD 健康检查 IP+HTTPS 必败）、P1×9（AUD-005 guardian-consent 配置失实、AUD-006 TTS 音色硬编码、AUD-007 三端 token 策略不一致、AUD-008 40MB 模型无条件预下载、AUD-009 rollback 竞态、AUD-010 CONSENT 变量漂移、AUD-011/012 08 错误码与响应契约失实、AUD-013 analytics 反向幽灵）、P2×27（AUD-014~040）、P3×19（AUD-041~059）、过度设计保留 AUD-060~062、僵死代码 AUD-063~071；**用户裁决**：声纹免密登录系统非过度设计（对小朋友最合适入口，后续默认本地声纹模式，P0 安全缺陷不受影响仍必修）、EntitlementFilter 已冻结（frozen/38）不纳入；修复任务后续统一排期（批次 A~E 见 doing/71 §10），本表任务行待排期后逐项登记。
> 7. **DOC-062 登记**（2026-08-06）：doing/63、64、65（main 线独立编号，与 develop 线 63~65 同号异题）全部实施完成，最终态并入主文档——**06 §3.4**（doing/63 LLM 主备：LLM_PRIMARY_*/LLM_BACKUP_* 任意双供应商 + LlmExtraBodyConfig 按 base-url 注入 + 旧名回退链 LLM-GEN-012；06 §2/§5.2/§7.2/§7.3/§8.1 与 03 §配置示例、04 §3.2/§11 旧命名引用同步更新）、**06 §3.5**（doing/64 加密开关：ENCRYPTION_ENABLED 默认 false 终态决策 + 开关语义 + 商业化解锁清单）、**04 §14**（doing/65 部署配置统一：新老套切换执行记录/教训/回滚通道 + DEP-001~008 配置统一结论 + 部署问题固化 5 项）；三文件归档 `design/his/`（只读溯源），doing 区仅剩 doing/71（DOC-061 审计清单）；DESIGN-OVERVIEW v5.5 §2.3 对照表 +3 行；主文档版本头同步（03/04/06）。
> 8. **DOC-063 登记**（2026-08-07）：**取消 CD 收敛部署通道（决策反转 AUD-060）**——已实际部署到环境，决定取消 GitHub CD 只做 CI，发布与部署统一走真实环境（deploy.sh 唯一通道）。深度分析与方案落 `design/doing/72_取消CD收敛部署通道_方案与SPEC.md`：14 个坑处置归属表（11 项随 CD 取消关闭、3 项通用教训固化 deploy.sh：build 重试/健康探针/nginx）；cd.yml 已删除（Git 历史可追溯）；deploy.sh 增强（compose build 重试 3 次 + .env CD 残留 IMAGE 变量自动清理）；DEPLOY-GUIDE 全面改写（§二架构/Step 5-7/本地部署环境配置/文件清单/镜像加速方案 B 停用）；doing/71 AUD-002/004/009/035/053 🗑关闭、AUD-003 保留降 P2、AUD-060 ⚠️反转；CI 零改动（ci.yml 无镜像构建推送）；服务器清理项（.cd-state-* 删除、.env IMAGE 残留清理、ghcr 镜像清理）见 doing/72 §3.3；重新引入 CD 演进条件（多环境/带宽≥10Mbps/合规留痕）见 doing/72 §2.4，frozen/42 挂账。
> 9. **DOC-064~066 登记**（2026-08-07）：**DOC-064** 台账修正 3 处——doing/71 AUD-061（备份 cron 路径断裂补正）、his/57 P8（仅修非 prod compose 补正）、ARCH-003（类别/情绪收敛未竟补正），修正机制：追加修正记录不改历史结论；**DOC-065** DC-004 双部署通道去向——未纳入 doing/72 实施（YAGNI），由 doing/71 §7 AUD-060 批次 D 议决处理完毕（2026-08-06：CD 为主、deploy.sh 仅限紧急热修，DEPLOY-GUIDE Step 7 第 3 点改述）；**DOC-066** doing/72 合并归档——最终态并入主文档：**03 §2.3.2**（DC-012 ChatRoom 六态纯函数 computeBoboState + useVoiceCallMode 收紧）·**§2.7.2**（DC-005 认证传输五能力 authFetch/refresh/tokenStorage/apiError/sessionExpired）、**04 §3.2.1**（DC-003 配置透传契约）·**§5.6**（DC-004 双部署通道职责）·**§8.1**（DC-002 备份 cron 排障）、**08 §3.9**（DC-006/007 声纹域下沉与注册收敛）、**09 §5.13**（DC-001 风险单一类别源/DC-008 情绪收敛/DC-010 策略下沉）、**10 §6.14**（DC-011 音色引擎适配器）·**§7.6.4**（DC-009 唤醒词模型加载器）；文件归档 `design/his/72`（只读溯源），doing 区仅剩 doing/71（DOC-061 审计清单，批次 E 待排期）；主文档版本头同步（03/04 v3.3、08/09 v3.2、10 v3.1）；DESIGN-OVERVIEW v5.8 §2.3 对照表 +1 行；本表「方案与SPEC」列引用同步改为 his/72。
> 10. **DOC-067 登记**（2026-08-07）：doing/71 深度审计问题清单合并归档——AUD-001~071 批次 A~E 全部闭环：批次 A（AUD-001~004 P0×4：声纹 verify 租户维度+双层过滤+阈值 0.70 对齐、setup-server/cd.yml 目录断裂、test/prod 容器名、CD 健康检查，DEPLOY-GUIDE 改述）、批次 B（AUD-005~013 P1×9，AUD-013 analytics 三端点回填 08 §5.5）、批次 C（AUD-014~040 P2×27）、批次 D（AUD-063~071 僵死代码清理 + AUD-060~062 议决落定，03 §4.2.1 冻结登记）、批次 E（AUD-041~059 P3×19：RateLimiter 指纹限流、CI/CD 门禁、分页安全化 AUD-043、前端隐私/Dashboard/大屏等）；合并前修正：03 与 SystemConfigProperties 声纹阈值 0.55 失实→0.70（AUD-001 对齐）、VoiceprintVerifyService 构造器补 @Value 装配（原启动必失败）、AUD-043 分页改造 10 个测试类 mock 回归（selectPage 同步）；文件归档 design/his/71（只读溯源），doing 区清空（仅 .gitkeep）；DESIGN-OVERVIEW v5.9 §2.3 对照表 +1 行；本表「方案与SPEC」列引用同步改为 his/71。
> 11. **DOC-068 登记**（2026-08-07）：his/72 头部状态字段失实附注——归档文件头部仍为「⏳ 待议决（12 个深化候选已定稿，待选定后进入设计细化与实施）」，未随 DOC-066 更新；实际 DC-001~012 全部实施完成（11 项实施 + DC-004 移交 AUD-060），落点见 03 §2.3.2/§2.7.2、04 §3.2.1/§5.6/§8.1、08 §3.9、09 §5.13、10 §6.14/§7.6.4；his/72 只读溯源不改文件，溯源以落点章节为准（追加修正记录不改历史结论，照 DOC-064 模式）；DOC-066 归档发起经项目负责人确认（2026-08-07）。
> 12. **DOC-069 登记**（2026-08-07）：doing/72 取消CD收敛部署通道合并归档——决策反转 AUD-060（2026-08-06「CD 为主」→ 2026-08-07 实战反转：3Mbps 带宽 CD 镜像 pull 模型成本远大于收益）；最终态落点 04 §4（镜像策略 GHCR 停用）·§5.1（两段式流程）·§5.2（CI 最终态含 G1-G4）·§5.3（CD 取消与回滚语义）·§5.4（secrets CD 停用标注）·§5.6（发布通道最终态）·§5.7（重新引入 CD 演进条件，frozen/42 挂账）+ 03 §9（CI/CD 行）；文件归档 design/his/72_取消CD（与 his/72 候选清单同号异题，文件名可区分）；DEPLOY-GUIDE §二/Step 5-7/secrets 表实施期已同步；归档发起经项目负责人确认（2026-08-07）。
> 13. **DOC-070 登记**（2026-08-07）：doing/73 家长端 Taro 迁移（P0）合并归档——parent-h5 自 Vite SPA 原地迁移 Taro 4 + React 18.3.1（H5 产物行为/URL/部署等价，weapp 通道配置就绪未启用）；最终态落点 **12**（适用对象行/最新方案口径行/分阶段表 P0/P1 已落地/技术选型框架表 4 处）+ **08** §4.1（家长端技术形态行）+ **frozen/43** 实态注记（P2 小程序设计 PARENT-WX-001~006 继续有效，企业主体认证仍为硬门槛）+ **his/26** 修正说明追加（历史快照保留原状，最新口径以 12 与 his/73 为准）；文件归档 design/his/73（只读溯源），doing 区清空（仅 .gitkeep）；DESIGN-OVERVIEW v6.1 §2.3 对照表 +1 行；归档发起经项目负责人确认（2026-08-07）。
> 14. **DOC-071 登记**（2026-08-07）：doing/75 家长端老师端风格统一（青屿方案 A）合并归档——Sider 深青 #163B38/激活项青绿软填充 rgba(43,168,160,0.28)/卡片 16px+青屿阴影/三端 --ms 语义 token 统一，20 页面级对象全量优化（§7.7：家长端 4 页 + 老师端 4 页级对象 + 12 面板）；最终态落点 **08** §4.1（落地载体追加形态 token 变量名 --ms-radius-card/--ms-shadow-card 等 + 保留项更新：紫 #722ed1 已收编移除、BigScreen 复核确认保留、情绪分类色/中性灰阶保留）；文件归档 design/his/75（只读溯源）；DESIGN-OVERVIEW v6.1 §2.3 对照表 +1 行；归档发起经项目负责人确认（2026-08-07）。
> 15. **DOC-072 登记**（2026-08-08）：doing/76 全项目深度审计整改（T1 BEACON 数 字修正 / T2 删 counseling-tenant 僵尸目录 / T3 危机热线配置化 / T4 Controller 禁 Mapper 分层纪律 / T5 SessionState Lua 原子化）合并归档——最终态落点 **03** §3.3 （分层纪律：Controller 禁注入/import MyBatis Mapper，数据访问下沉领域 Service；12 Controller、58 处 Mapper 清理；纪律钩子 code-engineering §3.5 + scripts/check-commit.sh 提交拦截）+ **09** §5.14.3（危机热线配置化：`mindsafe.safety.crisis-hotline` 注入 + 环境变量 `MINDSAFE_CRISIS_HOTLINE` 覆盖 + 缺省回退常量 400-161-9995）；1783 单测全绿，10 个原子提交已推送 origin/main（bb8d16c..8805ec7）；文件归 档 design/his/76（只读溯源），doing 区清空（仅 .gitkeep）；DESIGN-OVERVIEW v6.2 §2.3 对照表 +1 行；归档发起经项目负责人确认（2026-08-08）。
> 16. **DOC-073 登记**（2026-08-08）：doing/77 架构深化候选清单（improve-codebase-architecture 全量审查，B1~B6/F1~F6/D1~D6 共 16 候选）三线实施后合并归档——最终态落点 **09** §3.11·§5.14.3（B1 危机热线五源收敛：`CrisisHotlineProvider` 单一权威源 + 五路径（Layer1/RED 分年级/召回/时长引导/L5 模板）统一 `render()` 渲染，12355 冲突消除，全仓库字面量仅剩兜底常量一处）+ **06** §4.0（D1 配置深合并单源化：tts/voice 各放 config_loader.py，加载优先级 env > yaml > 代码最小兜底，矩阵类数据 config.yaml 权威单源，深合并语义显式测试）+ **03** §2.7.3（F1+F2 三端请求语义收敛：student api() 切 authFetch 接缝、parent success 契约统一、publicFetch 五处裸 fetch 收敛）；未议决 13 候选（B2-B6/F3-F6/D2-D6）拆出 doing/78 轻量决策入口（详细分析溯源 his/77）；全量回归：前端三端 vitest 1189 项 + Python pytest 87 项 + 后端 783 项 0 失败（counseling-app 12 环境依赖 IT 除外）；4 个原子提交（9cfaed0/d3d2e5e/3ff4d66/2d21aeb）；文件归档 design/his/77（只读溯源），doing 区仅剩 doing/78；DESIGN-OVERVIEW v6.3 §2.3 对照表 +1 行；归档发起经项目负责人确认（2026-08-08）。
> 17. **DOC-074 登记**（2026-08-08）：doing/79 架构深化候选清单第三轮（improve-codebase-architecture，参数「已经审计过的部分排除在外，剩余部分审计」）候选清单落 doing/79（候选清单 + Top 3 SPEC 一体）——排除基线：DC-001~012（his/72）、B1~B6/F1~F6/D1~D6（his/77，13 未议决在 doing/78）、AUD-001~071（his/71）、DOC-072 T1-T5（his/76）、ARCH-001~010（his/61~70）；22 新候选（BA-01~08 后端 / FA-01~08 前端 / DA-01~07 部署），Strong×4（BA-02 教师导出/周报 classScope=null 全校越权——与 P1 resolveClassScope 修复意图冲突；DA-01 tts Dockerfile L20 COPY 漏 tts_engines.py/tts_policy.py 下次发布必 crash-loop；FA-01 风险等级常量 6 处漂移含 0 级 undefined/1-2 级同色；FA-02 THEME_STYLES 双副本）+ Worth×9 + Speculative×9；全部 Strong 候选代码级复核实锤（0 处 agent 报告失实）；Top 3 深度 SPEC 定稿（doing/79 §27 BA-02 班级范围强制收敛 / §28 DA-01+DA-07 镜像修复+CI 构建冒烟 / §29 FA-01 riskLevel.ts 单源），其余 19 候选实施要点表 + 建议批次（§30）；HTML 可视化报告 tmp/architecture-review-20260808-090132.html（git 忽略）；doing 区：78 + 79；DESIGN-OVERVIEW v6.4、BEACON 同步登记。
> 18. **DOC-075 登记**（2026-08-08）：doing/78 架构深化候选清单续（DOC-073 拆出 13 未议决候选 B2-B6/F3-F6/D2-D6）14 候选七批全部实施——B2 nudge 配置单源（NudgeProperties @ConfigurationProperties）/ B3 RedisChatMemory 收编 / B4 文案模板化（prompts/style 9 性别风格 + prompts/fallback 兜底 + 模板路由）/ B5 TeacherService  分页安全化（范围查询收敛 SessionAccessService）/ B6 情绪文案收编（EmotionVocabulary 权威词表 + 消费点未知兜底「未知」）/ F3 usePolling / F4 emotionMeta 共享模块 / F5 browserSpeak 复用 / F6 麦克风会话模块 / D2 voice 测试补全（dashscope ASR e2e）/ D3 透传契约泛化（verify-config-passthrough）/ D4 deploy.sh retry 执行器收 敛 + load_env_var 单点 / D5 tts health DEGRADED 语义消费（降级≠宕机）/ D6 restore.sh TENANT_SCHEMA 参数化 + setup-server GHCR 清理；全量回归：后端 1383 项（ai 508 + service 875）+ 前端 1221 项（student 873 + teacher 223 + parent 125）+ Python 110 项（voice 33+1skip + tts 77）0 失败；code-review 修正：dashscope 顶层不暴露 Recognition（High-1 必 AttributeError）→ 子模块显式导入 + api_key 注入（23 项测试含回归）；已知取舍 §5.1（EmotionDiary 双平静 = DC-008 词表粒度，测试显式断言）；文件归档 design/his/78（只读溯源），doing 区仅剩 doing/79；DESIGN-OVERVIEW v6.5 §2.3 对照表 +1 行；归档发起经项目负责人确认（2026-08-08）。
> 19. **DOC-076 登记**（2026-08-08）：doing/79 架构深化候选清单第三轮（DOC-074）23 候选五批全部闭环合并归档——批次 A：BA-02 教师导出/周报班级范围强制收敛（exportStudents/weeklyReport 接入 resolveClassScope，null=全校路径消除，TeacherClassScopeTest 三用例扩展）+ DA-01 tts Dockerfile COPY 补拷引擎模块（voice 核对无同类遗漏）+ DA-06 deploy.sh 部署前置 prepare-models --verify 门禁 + DA-07 CI docker-build-smoke job（只 build 不推送）；批次 B：FA-01 riskLevel.ts 单源（6 处替换 + 0 级补全/1-2 级拆两色/标签统一）+ FA-08 OverviewPanel 单一 load + mountedRef + FA-03 useECharts hook + ProfileRadarChart 按需注册 + FA-04 SessionMessagesDrawer 共享（QualityPanel 补 cancelled 守卫）+ FA-02 immersiveStyles.ts 单源 + FA-05 muted localStorage 持久化；批次 C：BA-01 TTS 假 API 删除（2 端点 + 3 类，openapi 同步）+ BA-03 mood-check 落库 RelaxationSession + BadgeService 徽章统一入口 + BA-04 MessageSummary 策略上移 service 单入口（ObjectMapper 注入，删实体工厂与零消费字段）+ BA-05 groundedness 伪信号删除（identifyContentGaps 保留——真实消费 EditorialWorkflowService，§6.1 分析过时）+ BA-07 ToolboxService 合并 AuthUserService + BA-08 outbox markDead 接入 AlertService + WeComAlertService 构造器注入 + DataAnalytics 三端点 javadoc 冻结声明 + 双 trend 合并；批次 D：FA-06 useChatRoomPanels + ChatRoomHeader（595→529 行）+ DA-02 voice /health 三态 + alert-rules 2 条 + services-overview dashboard + service-manager 消费 + DA-03 metrics_common.py 复制共享（tts/voice 逐字节一致 + CI diff 门禁）；批次 E 议决：DA-04 发布后置冒烟门禁（方案 B——deploy 现场执行 smoke-test.sh，失败门禁中止 + SKIP_SMOKE=1 逃生口；教师/管理员链路凭据不进 ssh 命令行由 *IT.java 覆盖）+ DA-05 CI shell-tools-test job（六件套 + backup-common）+ 删 tests/integration 空壳目录；BA-06 已并入 frozen/38 不再单独跟踪（EntitlementFilter 权益映射漂移：FEAT 映射永不命中 + BASIC/PREMIUM 恒不可达 + 每请求 selectById；解冻时二选一议决，2026-08-08 项目负责人指令）；最终态落点 **03** §2.3.3·§4.2.1（FA-06/BA-01~08）+ **04** §5.2·§5.6·§9.2~9.3（DA-01~07）+ **08** §2.5·§2.6·§4.1·§5.5（BA-02~04/FA-01~02）；全量回归后端 1383 + 前端 1221 + Python 110 全绿 + 六件套 7/7 PASS；4 原子提交 + 1 提交（6157213）；文件归档 design/his/79（只读溯源），doing 区清空（仅 .gitkeep）；DESIGN-OVERVIEW v6.6 §2.3 对照表 +1 行；归档发起经项目负责人确认（2026-08-08）。
> 20. **DOC-079 登记**（2026-08-08）：doing/80 深度审计问题清单第四轮 + doing/81 架构深化候选清单第四轮实施完成（批次 A/B 闭环，待合并归档）——doing/80 批次 A（SPEC-A1~A6 P1 六项：B-01 预警班级范围下推 SQL `getAlertsForExport`（导出独立上限 5000 不再被钳 100）+ 班级学生集合下推 / D-01 prod 端口收口 127.0.0.1:18082:8080 对齐 04 §3.1 铁律 / D-02 restore.sh 恢复前停 backend + 演练指引 / D-03 DEPLOY-GUIDE cron 路径改实际 deploy/backup.sh + backup-common 防回潮断言 / F-01 teacher-web `[data-theme='dark']` token 覆盖层 / F-02 前端测试计数 CI 同级实跑回写 1237）批次 B（SPEC-B1~B7：his/79 BA-01 归档修正（VoiceDegradationPolicy 保留在用）+ design/03 落点 / 声纹阈值四文档统一 0.70 / 告警规则三处统一 10 条 / 覆盖率目标/达成/门禁三概念分行 / verify-config-passthrough-test.sh 入 CI / design/02 多租户行级隔离表述 + BEACON#6 / scripts/archive 与 parent-h5/src/api 死目录清理 + README/STRUCTURE 对齐）；doing/81 批次 A（BA-09 nudge Redis 单一真值源：getNudgeCount/getLastNudgeAt/tryNudge Lua 原子 + NudgeConcurrencyIT + SessionState.canNudge/markNudged 删除 / BA-10 消息读取单点化 readSessionTranscript + SessionSummaryUpdater 收编 / BA-11 CounselingSessionStore 仓储（10 用例）+ 编排器 3 Mapper 降为 UserMapper 单点 + 保密告知收编 MessageSummaryService / DA-08 config_loader diff 门禁 / DA-09 verify-model-names.sh 入 CI / DA-10 voice Dockerfile ARG 拆除 + 默认值对齐 / DA-11 deploy-lib.sh 纯函数 + 测试入 CI）；全量回归：后端 BUILD SUCCESS（含 counseling-api 3 遗留用例同步 getAlertsForExport）+ 前端 1237（884/228/125）+ Python 118 + shell 十二件套全 PASS；doing/80、doing/81 状态标记已实施待合并归档（与 his/80 部署计时、his/81 部署审计同号异题，归档时文件名可区分）；批次 C/D（P2/P3）与 R-1~R-7 待议决。
> 21. **DOC-080 登记**（2026-08-08）：doing/80 §12 待议决 R-1~R-7 全部拍板（项目负责人指令：按分析建议处理，合并项并入对应任务跟踪，**不启动实施**）——**R-1（D-09 镜像加速源）选 A**：改阿里云官方 ACR 加速地址（setup-server.sh + 服务器 daemon.json 现场同步，照 DOC-072 脚本与现场一致教训），独立任务待排期（S）；**R-2（D-07 test compose GHCR 死链）选 A**：镜像改 `mindsafe/*:local` 本地构建（先 deploy.sh build 后 up；顺带检查 AUD-003 容器名冲突挂账项），独立任务待排期（S）；**R-3（F-05 shared 边界）选 B 改良**：维持相对路径（单仓同版本发布，workspaces 收益不足），删 emotionLabels.ts 垫片 + shared 测试入 CI 门禁兜底——**合并 FA-16**（doing/81 批次 B）；**R-4（D-23 Playwright）选 B**：预留态登记保留——审计结论过时（smoke-test.sh 31 断言已按 DA-04 接线 deploy.sh 发布后置冒烟门禁，design/04 L222 登记），仅 playwright 浏览器 E2E（config + 3 spec 120 行）未启用，文档标注预留态待排期（S）；**R-5（B-09 TeacherService 上帝类）选 B 有条件**：维持观察（无行为缺陷证据，纯重构收益低），统计域改造时顺势拆 DashboardStatsService——**合并 BA-12/BA-13**（doing/81 批次 B）；**R-6（D-22 tts 异常处理）选 A**：全局异常 handler + dashscope 显式超时（成本极低，TTS 主链路收益真实）——**合并 B-02**（doing/80 批次 C）；**R-7（B-14 话术硬编码）选 B 改良**：维持代码内维护（心理干预话术属预审核合规内容，走发布评审比运行时改 DB 更可控），TEMPLATES 从 Controller 下沉 service 层恢复分层，独立任务待排期（S）。
> 22. **DOC-081 登记**（2026-08-08）：EmotionDiary「双平静」已知取舍（DOC-075 §5.1）决策落地——05 系统测试指导驱动的生产 UI 遍历测试（第 3 轮 bfs3）复现 calm/neutral 同译「平静」同面板重复选项；拍板方案：打卡面板展示层去重（移除 calm 入口、仅保留 neutral），词表单一源 EMOTION_META/EmotionVocabulary 不动（后端 calm 仍合法，对话情绪采集不受影响），趋势图未知/历史码值兜底改显式中性引用（不依赖数组索引防错位）；落点 frontend/student-h5/src/components/EmotionDiary.tsx + src/test/EmotionDiary.test.tsx（断言 6→5 情绪、平静 ×2→×1）。
> 23. **DOC-082 登记**（2026-08-08）：学生端对话窗口全面测试驱动批量修复——2 项修复 + 全面复测：(1) PWA SW 自动更新机制（main.tsx 新增 controllerchange 即时 reload + 60s 周期主动 update + waiting 状态 SKIP_WAITING；vite.config.js 原 sw.js 已有 skipWaiting+clientsClaim 仅补客户端感知层）；(2) 情绪集首页 EmotionSelect 与 EmotionDiary 打卡面板统一（shared/emotionMeta 新增 STUDENT_EMOTION_TAGS=['happy','sad','angry','scared','nervous'] 常量，两端 EMOTIONS 数组都引用此基线；消除原来打卡含平静 vs 首页含害怕的差异；calm/neutral 同译去重顺带落实）；测试同步 EmotionDiary 断言 6→5 + "害怕" 新增；前端三端 tsc 0 错 + student-h5 928 单测全绿；落点 frontend/student-h5/src/main.tsx + src/components/EmotionSelect.tsx + src/components/EmotionDiary.tsx + frontend/shared/src/emotionMeta.ts + src/test/EmotionDiary.test.tsx。

> 24. **DOC-083 登记**（2026-08-09）：对话窗口深度测试发现 P0-1 — WelcomeGuide 全屏遮罩（z:9999）未设 pointer-events，导致新用户首次进入情绪选择页时点击情绪按钮被引导层拦截，必须先主动点击「跳过」才能选情绪；修复方案：WelcomeGuide 根容器加 pointer-events:none，进度点/标题/文案/下一步/跳过/滑动提示所在「交互岛」单独开 pointer-events:auto，引导可用 + 下方情绪按钮可点。落点 frontend/student-h5/src/components/WelcomeGuide.tsx。

> 25. **DOC-085 登记**（2026-08-09）：Browser Agent 三端 Web 界面自动化遍历测试设计登记——方案与提示词单一事实源落 `design/doing/82_BrowserAgent三端Web界面自动化遍历测试设计.md`（承接 R-4 Playwright 预留态，DOC-082）：30 场景案例（S-01~10 学生端 / T-01~08 教师端 / P-01~06 家长端 / L-01~06 三端联动）+ 每场景可执行 Browser Agent 提示词（环境/步骤/断言/截图记录四要素）+ 问题登记规范（reports/browser-test/ISSUES-<端>.md，按端+场景汇总，BUG 条目 P0-P3 分级 + OPEN→FIXED→VERIFIED→REGRESSION 状态机）+ 修复-部署-复测闭环（每端测试完→自动修复（TDD）→自动部署（deploy.sh/compose）→自动复测，3 轮上限，收敛定义 P0=0 且 P1=0 且 P2/P3 未关闭 ≤3，超限升级人工）；语音类（声纹 remote/ASR/TTS 真实链路）因 test compose 不含 voice/tts 标记 SKIP-语音，断言降级路径照常；执行顺序：环境准备→学生端→教师端→家长端→联动场景→汇总归档；ticket 见 §二十九。

> 31. **DOC-091 登记**（2026-08-09）：无屏交互终端配置体系专题——doing/84 方案与 SPEC 生成 + frozen/74 解冻至 doing/74（仅加引用）。doing/84（设计单一事实源 = `design/doing/84_无屏交互终端配置体系_方案与SPEC.md`）：承接 doing/74 §2.4/§3.1/§4.1/§4.5/§8.4 配置面页面级落地——21 项同类产品调研（开源生态 7 / 消费级 IoT 7 / 儿童陪伴硬件 7，含小智 6 位码绑定、华为回连检查状态机、萤石机身标签、微信 scene 短码等）+ 6 类配置页面（扫码入口/配网页/绑定/声纹录入/状态/管理台 M13）+ 机身二维码三层规范（静态码 URL+deviceCode / 绑定验证码 / P2 动态码）+ 配置状态机（扫码→连热点→配网→回连检查→绑定）+ device 域 API 与 4 表 + P0/P1/P2 路线（CFG-001~012）+ EARS AC-84-01~28；frozen/74 解冻（2026-08-09，文件迁移 design/doing/74，主体 §1-14 零改动，仅头部状态/关联/下一步 3 处加 doing/84 引用）；DESIGN-OVERVIEW v6.13 同步；ticket 见 §三十二。
> 52. **DOC-118 登记**（2026-08-12）：doing/92 第五轮架构深化候选清单合并归档——R-001~029 全部议决闭环（19 实施 + 3 议决不实施 R-012/018/029 + 2 冻结移交 frozen/92/93 R-006/027 + 2 排期前端批次 R-001/R-003 + 1 部分 R-004）；最终态并入 03 §5.3（TokenType/parseOnce/TTL 缓存/schema 常量）+ 09 §3.4（SAFE-202 召回语义改追加更正 + reviewJson 落库 + 撤回删除范围清单 + R-007 重新授权）；git mv 至 his/92，doing 区清空（仅 .gitkeep）。
> 52. **DOC-116 登记**（2026-08-11）：doing/90 轻量安全扫描报告合并归档——git mv 至 his/90（第三文档，同号异题）；完成度核验：19 项扫描全 ✅（P0/P1 0 项）+ P3 建议实施（8ee9b505）+ 改进建议核验闭环（070a2bc0）；doing 区剩 87/88/89/91/92。
> 51. **DOC-115 登记**（2026-08-11）：第五轮架构深化候选清单（improve-codebase-architecture，排除前四轮已审计范围，直接生成 md）——doing/92 新建（R-001~029：student-h5 API 无端点登记【Strong】/consent 撤回后无法重新授权【Strong 合规】/业务日界服务器时区【Strong】/JwtTokenProvider 前缀剥离 4 处重复【Strong 近三天事故根因】等 29 项；删除测试 10 项含 ChartCard 已删除证实/01_schema.sql 过期 16 版/DEMO2026 后门）；首要建议 R-007→R-010→R-016。
> 50. **DOC-114 登记**（2026-08-11）：第四轮架构深化候选清单（improve-codebase-architecture，排除前四轮已审计范围）——doing/91 新建（Q-001~010：敏感类别双套【P0】/忽略名单三天三连追加【P0】/平台表 schema 边界【P0 独立批次】/降级话术数据面污染/同步辅助无超时/错误码面碎片/迁移序列一致性/指标口径 N-004 关联/CI 分层/日志脱敏双处）；首要建议 Q-002→Q-001→Q-004。
> 49. **DOC-113 登记**（2026-08-11）：doing/90 合并归档——双文档 git mv 至 his/90（第三轮架构深化候选清单 + 前端缺陷与 IP 解析 SPEC）；doing/90 10/10 处理完毕（9 实施 + P-003 冻结移交 frozen/90）后按 §4 合并；doing 区剩 87/88/89。
> 48. **DOC-112 登记**（2026-08-11）：P-003 声纹 pgvector 冻结移交独立专题——doing/90 P-003 ❄️（项目负责人指令：不在本专题处理），新建 frozen/90 声纹向量化独立专题（根因：生产数据回填 + 阈值语义调优 + 写入链路改造，独立批次）；doing/90 全部处理完毕（9 实施 + 1 冻结移交），满足合并条件待确认。
> 47. **DOC-111 登记**（2026-08-11）：第三轮架构深化候选清单（improve-codebase-architecture，排除前三轮已审计范围）——doing/90 双文档：①候选清单（P-001~010：IP 解析两套语义/四空壳域/声纹 pgvector/Prompt 缓存/LoginPage 真实 UI bug×2/nginx 声纹限流/metrics_common 复制/tenant 漂移/等级映射重复/小域策略）；②前端缺陷与 IP 解析修复 SPEC（P-005+P-001 首要批次：ClientIpResolver 最右语义 + LoginPage 反引号 + PIN 上限 6，AC-90-01~06）；接线状态更正（CaseLifecycle/VoiceEmotion/TrendAnomaly/Entitlement/MoodCheck 均已接线）。
> 46. **DOC-110 登记**（2026-08-11）：非 device 域架构深化候选清单（improve-codebase-architecture 第二轮，排除 device/toc 域）——doing/89 双文档：①候选清单（N-001~013：认证域碎片化/唤醒词 23 次热点/家长域 withdrawn 旁路/统计口径三处/摘要域租户红线/会话 23 参构造/教师域 980 行/OpsController 22 端点/画像域接缝/记忆域评分/前端语音 DSP/面板样板/部署审计）；②首要建议 SPEC（N-001 认证域 + N-003 家长域 withdrawn 旁路：LoginRateLimiter 接口 + AuthProvider 接缝 + ParentIdentityResolver 统一解析 + WeeklyReportService 下沉，AC-89-01~08）；与 frozen/89 同号异题。
> 45. **DOC-109 登记**（2026-08-11）：无屏终端域架构深化候选清单（improve-codebase-architecture 聚焦近三天变更）——doing/88 新建（AD-001~009：设备档案浅门面深化/上报安全通道接线/租户名单规则源/绑定归属校验/配置面授权分裂/声纹状态机原子化/Controller 适配层统一/前端双客户端/管理端路由注册表）；走查中修复 4c64ad9 编译回归（84e78df）；首要建议 AD-002→AD-004 合并批次（设备身份与归属校验模块）；design/13 领域词汇表 device 域术语待补。
> 44. **DOC-108 登记**（2026-08-11）：74/84/85 三专题合并设计归档（项目负责人指令：合并设计文档 + 更新测试指导/自动化测试方案 + 回归测试）——最终态并入 01 §六（无屏交互终端：A/B/C 三分 + 配置状态机 + 关键资产）、08 §六（无屏终端配置体系：6 页面 + 端点 + V39/V43 + AC-84）、12 §5（toC 家庭版：能力落地表 + 页面 + 验收）；三文件归档 his/74、his/84、his/85；doing 区仅剩 87；05/15 测试文档同步更新；DESIGN-OVERVIEW v6.24。
> 43. **DOC-107 登记**（2026-08-10，merge 补登）：doing/86 后台管理端部署验证专题合并归档（全部闭环）——4 项验证通过（监控栈/指标看板/告警中心/账号引导）+ 2 项移交（降级演练 AC-6 → frozen/88、档位联动 → doing/87）；文件归档 his/86（编号修正：原 DESIGN-OVERVIEW 误引 DOC-103 → DOC-107，与 TASK-TRACKER 既有编号对齐）。
> 42. **DOC-106 登记**（2026-08-10，merge 补登）：doing/87 M3 运行时档位联动独立提升小专题生成——doing/86 验证项 5 剥离（管理端手动切换记录型已上线，补齐 tts/asr/ser 运行时消费链路 + /health 档位 + TTL + fail-open）；方案与 SPEC 见 doing/87，ticket 见 TASK-TRACKER §三十四 RUNTIME-001~005（编号修正：原误引 DOC-102 → DOC-106）。
> 41. **DOC-105 登记**（2026-08-11）：三专题（74/84/85）剩余任务移交冻结跟踪——① **frozen/89 新建**（toC 数据链路依赖跟踪：TOC-004 成长报告 / TOC-005 预警推送，根因=toC 对话/风险数据链路未实施，解冻条件=toC 对话链路立项）；② frozen/73 §九 追加 CFG-012（L1 动态码加密，NST-HW-02 二期）+ TOC-006 灯光/固件执行；③ frozen/43 登记 CFG-011（scene 短码，W-1 前置）；④ 84/85 文档状态同步（CFG-011/012/TOC-004/005 → ❄️ 冻结移交，当前专题不再跟踪）。**三专题当前专题跟踪清零**：74 无剩余（软件侧完成）、84 CFG-001~010 ✅ + 009/011/012 冻结移交、85 TOC 7/10 ✅ + 004/005/006-灯光 冻结移交。
> 40. **DOC-104 登记**（2026-08-10）：84↔85 设计承接端到端联通测试 + 新页面风格统一——① 新建 tocFlow.e2e.test（自动模拟全链路状态机：扫码自检→设备回连 UNACTIVATED→ONLINE_UNBOUND→toC 注册建档→家庭绑定 ONLINE_BOUND→设备列表→远程管理偏好→pullConfig 下发→隐私删除回出厂态，mock fetch 层维护共享设备状态，3 用例验证 84 配置状态机产物被 85 家庭版全链路消费、85 收口后 84 状态复位）；② 5 个新页面（device/toc-login/toc-profiles/toc-devices/toc-privacy）scss 统一为青屿令牌体系（--ms-primary #2BA8A0 治愈青绿/--ms-bg/--ms-card/--ms-radius-card/--ms-shadow-card，清除错误令牌 --ms-text-primary 与蓝色 #3370ff fallback、device 页硬编码色值全部令牌化）；parent-h5 191 用例全绿 + tsc 0 错。
> 39. **DOC-103 登记**（2026-08-10）：doing/85 toC 家庭版批次 A~C 实施——TOC-001 账号体系 + TOC-002 家庭档案（9d82870，V42/toc_auth/toc_profiles + parent-h5 登录/档案页）；TOC-003 设备绑定 + CFG-010 配置引导联动（c71b3df，FAMILY 绑定 + 扫码页 toC 模式）；TOC-007 隐私控制（2b13356，删除不可逆 + X-Confirm）；TOC-008 二合一 DRY/RBAC 验证通过、TOC-009 云端 SaaS 隔离落地、TOC-010 回归门禁通过（后端全量 + parent-h5 185 全绿）；TOC-004/005 标注数据源依赖（toC 对话/风险链路未实施，YAGNI）；74 号剩余软件任务（CFG-010）随 85 联动完成。
> 38. **DOC-102 登记**（2026-08-10）：74 号 C 类（硬件/固件，非本项目开发）从当前专题（74/84）移出，单独合并至冻结任务跟踪——归口 **frozen/73 §九 C 类归口跟踪表**（新建：硬件 BOM/嵌入式输入/抱枕硬件/配网固件侧/**CFG-009 固件定制配网页**/硬件测试 7 项，实施事实源 doc/NST-HW-02 波波蛋硬件落地实施方案）；74 头部 C 类行标注「已移交冻结跟踪，当前专题不再跟踪」；84 号 CFG-009 状态 ⬜→❄️ 冻结移交（头部进度行/§4.2/§六.2/§九/附录 5 处同步）+ P1-B（M13）过时表述修正 🟫→🟩（203c4d5）；doing/74/84 软件侧实施完毕。
> 37. **DOC-101 登记**（2026-08-10）：doing/83 后台管理端 AdminConsole 合并归档（项目负责人确认完成前提后发起）——专题实施完成核验（ADMIN tickets 29/29 ✅ + P0 backlog ①~⑤ 收尾：① 平台登录防爆破 PlatformLoginGuard / ② token 会话级存储 / ③ 探针并行 / ④ 初始账号引导 / ⑤ 双轨收敛 19a468f + 部署验证 doing/86 通过 + OPS-MON 004/005 冻结移交 frozen/88）；最终态并入 **01** §六 平台管理后台 AdminConsole（M1~M13 能力域表 + 平台账号体系 DEC-007 + 平台级数据模型 V34~V41 + 冻结移交），文件归档 his/83_后台管理端AdminConsole设计方案（与 his/83 服务降级监控同号异题）；DESIGN-OVERVIEW v6.21。
> 36. **DOC-100 登记**（2026-08-10）：frozen/85 波波小伙伴 toC 家庭版解冻至 doing（项目负责人指令：纳入 doing 作为后续实施任务，toC 立项决策触发解冻）——design/doing/85 承接 74 号 B 类内容（toC 产品模式：账号体系/家庭档案/设备绑定/成长报告/预警推送/远程管理/隐私控制/二合一/部署/回归，TOC-001~010 待排期）；与 doing/84 CFG-010（toC 家长端配置引导）关联前置；关联 frozen/60 商用合规、frozen/43 家长端小程序化；DESIGN-OVERVIEW v6.20（冻结区移除 85）；ticket 见 §三十三。
> 35. **DOC-096 登记**（2026-08-09）：LLM 升级与成本跟踪专项冻结——本会话讨论「DeepSeek V4-Flash 定价 + 思考模式开关合理性」识别四个待办/风险项，合并为单一 frozen 专题统一跟踪，避免零散登记：**87-01** DeepSeek 涨价应对（官方计划近期上调定价，07 文档单生成本 15-20 元/生/年预估可能被突破，触发后复核 + 评估 GLM/Kimi 备供应商 + 更新 07 成本治理）；**87-02** spring-ai 升级 + 思考模式差异化（06 文档 D5 决策：离线任务应开思考，但 spring-ai 1.0.0 OpenAiChatOptions 不开放 customBody/extraBody，issue #4324 确认，跟踪 1.1+ 升级后实施，3 行代码 + 2 备选方案 B/C）；**87-03** DeepSeek V4-Pro 升级评估（官方 8 月初开放 API，价格 flash 3x，Agent 能力增强，待质量验证 + 成本 vs 质量权衡）；**87-04** 峰谷分时计费确认（报道 9-12/14-18 高峰 2x 价，待控制台账单核实）。新建 `design/frozen/87_LLM升级与成本跟踪.md`（132 行：4 跟踪项详情 + 现状快照 + 解冻后行动 + 关联专题 + 解冻流程 + 跟踪来源），DESIGN-OVERVIEW 冻结区 +1。
> 34. **DOC-095 登记**（2026-08-09）：doing/83 双文档合并归档（后台管理端 AdminConsole + 服务降级监控与告警，同号异题双文件）——最终态按主题并入主文档：**01** §六 平台管理后台 AdminConsole（十二能力域 M1~M12 状态表 + DEC-007 关键决策 + P0~P3 四期实施路线，原后续章节编号顺延）；**03** §8 监控运维（规则数更新 8→17 + 指标表补降级/业务指标 + §8.1 服务降级监控链路：3 降级规则契约/检测器 OPS-MON-007/采集器 OPS-MON-008/通知链/部署契约）、§5.2 平台表豁免（IGNORE_TABLES 恒忽略名单 8 表）、§5.3.1 平台管理账号体系（platform_admin + PLATFORM_ token + 四角色 + 防爆破）；**02** §6.6 平台级表（V34~V38：degradation_events/alert_events/platform_admin/service_health_snapshots/sys_config(+V38 种子)/sys_config_history/sla_escalation_log/usage_events + prompt_versions.status 列）；**07** §2.8.1 计量计费三层设计（usage_events 采集层先行已实现，rate_plans/subscriptions/billing 冻结待 frozen/38）。过程数据（to-spec/to-tickets/SPEC AC/ticket 表）不入主文档（跟踪在 TASK-TRACKER §三十/§三十一）；OPS-MON-006 状态 ✅；两文件归档 his/83（文件名可区分）；DESIGN-OVERVIEW v6.14、BEACON 演进日志同步。
> 34b. **DOC-095 修正登记（2026-08-10，追加修正不改历史结论）**：DOC-095 提前归档撤销——ADMIN tickets（§三十一 29 个）未实施完毕即归档，与 design-document-management §4「开发完成时合并」字面不符（项目负责人确认：主文档只承载最终完整版本，不记录过程）——① his/83 双文档回迁 design/doing/（实施态承接返回 doing/83，ADMIN tickets 跟踪不变）；② design/14 主文档撤销归档 his/14（DOC-098 的 14 号承接职责返回 doing/83）；③ design/01 §六 设计态回滚（章节编号顺延恢复，头部标注修正）；④ DESIGN-OVERVIEW v6.19 同步；后续归档纪律：以实施完成（ticket 全 ✅）为前提，不得提前归档。
> 33. **DOC-093 登记**（2026-08-09）：doing/84 toC 归属声明 + 待办——84 覆盖 toB+toC 统一配置体系（二合一），**终端侧通用配置**（扫码入口/配网页/设备绑定/配网流程）toB/toC 共用不受冻结影响；**toC 专属配置项**（家长端 H5 自助配置页等）归属 frozen/85（toC 家庭版，已冻结），待解冻后实施；**待办：84 逐项 toB/toC 标注工作后续纳入计划**（实施 doing/84 时同步处理，归属声明已写入 84 头部决策记录后）。
> 32. **DOC-092 登记**（2026-08-09）：doing/74 无屏交互终端多形态方案内容归属分类治理（项目负责人指令：分析哪些本项目没要开发、抽出子专题、其余非本项目开发转冻结）——**A 类（本项目 toB 软件要开发，保留 doing/74）**：§5 技术架构软件侧、§8.1~8.5 后端适配（终端设备管理 API/通信适配/无屏声纹编排/管理台模块/私有化对接）、§4.2~4.5 软件侧机制、§11 阶段 1 软件任务（配置面细化已在 doing/84）；**B 类（本项目没要开发，抽出子专题）**：toC 家庭版产品模式（74 §1.4 扩展二/§1.5/§8.6/§9 toC 维度/§14 中 toC）→ **新建 frozen/85 波波小伙伴 toC 家庭版_方案与SPEC（已冻结）**（10 个 TOC ticket TOC-001~010 待解冻立项 + toC-AC-1~10 验收标准；**2026-08-09 项目负责人指令：B 类一并先冻结**，解冻触发=toC 立项决策，关联 frozen/60 商用合规/frozen/43 家长端小程序化）；**C 类（非本项目开发，转冻结）**：硬件/固件/3D 打印/外壳/采购/波波 IP（74 §3.1 固件侧/§6 多形态实现/§7 嵌入式输入/§10 硬件方案/§9.1 硬件维度）→ 冻结归口 doc/NST-HW-02 波波蛋硬件落地实施方案 + frozen/73 实体机器人（互补）；74 头部新增「内容归属分类」表 + 相关章节标注（B 类抽至 doing/85/C 类冻结）。
> 30. **DOC-090 登记**（2026-08-09）：doing/83 双文档 ticket 去冗余整合（项目负责人指令：ticket 不冗余保存在设计文档）——删除降级监控文档 §九（ticket 工作包 7 片）与后台管理端文档 §十五（ticket 工作包 29 片），降级监控 §六 任务表压缩为引用行（内容已在 §三十）；设计文档仅保留设计规格（方案/表/API/风格/AC 定义），**ticket 单一事实源 = TASK-TRACKER §三十/§三十一**；§三十 执行顺序更新（002→003→004→005→007→008→006）；§三十一 说明更新（唯一跟踪表，AC 定义见设计文档 §13）；两文档残留引用清理完毕。
> 29. **DOC-089 登记**（2026-08-09）：ticket 跟踪表补登记（修正 DOC-087/088 遗漏）——OPS-MON-007/008 补入 §三十（原仅降级监控文档任务表）；**新增 §三十一 后台管理端 AdminConsole ticket 表（29 行 ADMIN-P0-01~P3-04，状态⬜ 待排期，含归属与跨专题依赖）**；原文档 §九/§十五 标注「执行跟踪见 TASK-TRACKER，本表为 ticket 设计定义」，确立「定义在文档、跟踪在台账」双层结构（对齐 OPS-MON 先例）；frontier：ADMIN-P0-01 与 OPS-MON-002 可立即启动。
> 28. **DOC-088 登记**（2026-08-09）：doing/83 双文档深度审计 + SPEC 开发计划——审计结论（代码实态核对）：① `SlaEscalationScanner`（P-05/WB-001：RED 5min/ORANGE 15min ESCALATE/冷却去重）**已实现**，M8 逾期扫描由「新增」改「复用 + 扩展」（sla_escalation_log 留痕/平台清单与转派端点/业务指标）；② `ModelCallLog.tenantId` 已存在，**R-4 关闭**（无需补列）；③ admin-web 页面数台账修正（24/14 → 实际 25，§八 清单）；④ M7 `prompt_versions` 无 status 字段（6.10 真新增）；⑤ 定时任务用 `@Scheduled` 先例 4 处（OPS-MON-007/008 组件落点据此定）；⑥ M2/M3/M5/M7/M9 Controller 端点/指标/规则全部核对通过（AdminPrompt 8 端点/KB 7 端点/Platform 4 端点/alert-rules 10 条/service-manager 根目录/tts metrics 单 label）；产出：后台管理端文档新增 **§13 SPEC 开发计划**（ADMIN-P0-01~08/P1-01~10/P2-01~07/P3-01~04 共 29 ticket + §13.5 开发准备清单 6 项），降级监控文档补组件落点与执行顺序（OPS-MON-002→003→004→005→007→008）与审计核对注；为启动开发就绪。
> 27. **DOC-087 登记**（2026-08-09）：doing/83 双文档衔接整合——`83_服务降级监控与告警设计.md`（**监控链路/数据层**：指标埋点 → 告警规则 → 通知 → 事件落库 → 部署演练）与 `83_后台管理端AdminConsole设计方案.md`（**管理视图/操作层**：M2 指标看板/告警中心、M3 降级矩阵/手动切换）职责边界厘清：监控链路实现统一归口降级监控文档，**新增 OPS-MON-007（降级事件检测器：指标增量轮询 → degradation_events auto/恢复事件落库，防抖 + 跳过 manual 覆盖点 + SETNX 锁，AC-9；提取自管理端 §5.3 3.3）与 OPS-MON-008（告警采集器：AlertManager 拉取 + AlertService 同步 → alert_events，AC-10；提取自管理端 §5.2 2.3）+ SPEC AC-9/AC-10**；管理端文档 M2/M3 改为消费侧并补数据源引用（3 条降级规则 → 告警中心、降级指标 → 指标看板/降级矩阵、degradation_events auto/manual 写入方划分）、§九 映射与 §11 实施路线依赖更新（M2 P1 依赖 OPS-MON-003/004/008，M3 P2 依赖 OPS-MON-007；P0 告警中心只读先行不依赖落库）。
> 26. **DOC-086 登记**（2026-08-09，**同号异题：develop 线**——与 main 线服务降级监控专题共用 DOC-086/doing/83 编号，文件名可区分，参照 DOC-077/078、his/72 与 72_取消CD 先例）：后台管理端 AdminConsole 设计方案登记——深度调研同类产品（教育 SaaS ClassIn 教务/监课/财务/子账号权限、希沃集控层级看板；通用 SaaS 三后台模型 + 中台标准模块：租户/订阅/计费/权限/运营管理；心理健康 SaaS 橙星云/心大陆/心灵伙伴：测评-预警-档案闭环、红橙黄绿四级预警、市-校-生多层级；计量计费模式：per-seat/usage-based/特性+SLA/计价计费分离）+ 代码实态盘点（5 个平台 Controller 可复用：Platform/AdminTenant/AdminUser/Admin/AdminPrompt；监控体系：Prometheus 3 job + 10 规则 + AlertManager→企微 + AlertService + service-manager.sh 六服务 UP/DEGRADED/DOWN；降级机制完备：ResilientChatModel 主备/TTS 三级/ASR 双引擎/SER_ENABLED/VoiceDegradationPolicy；缺口 7 项：无 admin-web 前端/配置无面板/监控无运营视图/降级无视图无开关/租户无套餐权益/计量无汇总/平台账号体系缺）→ 完整方案落 `design/doing/83_后台管理端AdminConsole设计方案.md`：M1 系统配置管理（配置注册表 sys_config + sys_config_history 变更留痕 + 敏感 SECRET 掩码 + 生效方式 HOT/RESTART 两级，不引入新配置源）/ M2 系统应用监控（服务拓扑三态 + 指标看板后端代理 Prometheus 白名单表达式 + 告警中心 alert_events + 部署历史 + service_health_snapshots 快照落库支撑 SLA 验证）/ M3 服务切换降级监控（降级矩阵实时视图 + 手动切换走 Redis 运行时覆盖键不落部署文件 + degradation_events 历史 + 影响面提示，语义「降级≠宕机」沿用 D5/DA-02）/ M4 租户计量计费（usage_events 计量 → rate_plans 计价 → subscriptions/billing 计费三层，对齐 design/07 99/159/259 元/生/年定价与 entitlement 三层，活跃学生快照 + model_call_logs LLM 聚合；**4.3~4.6 设计冻结待 frozen/38 解冻议决**）/ M5 租户管理（生命周期开通/暂停/恢复/归档 + 配额接线（现常量 500/200 未校验）+ 详情钻取预警分布）/ M6 平台基础（platform_admin 四角色 super_admin/ops_admin/finance_admin/audit + 审计 tenantId 可空平台级）；新增表 10 张；API 4 域（platform 扩展/ops 新增运维执行/admin 现有）；admin-web 前端新建（React 19+TS+Vite 同栈，**17 个业务页面**（2026-08-11 实态修正 AUDIT-DEEP-006：原登记 25 失实），/admin/ 路径）；实施四期 P0 底座（M6+骨架+服务拓扑只读，服务操作先走方案①SSH 人工）→ P1 配置监控深化 → P2 降级监控（运行时覆盖键）→ P3 计量计费（冻结）；开放问题 R-1~R-8（平台账号模型独立表 vs users、服务操作执行通道、配置热生效范围、model_call_logs tenant_id 核对、解冻时序、平台表行级隔离排除、ops_admin 最小权限、管理端 JWT 独立）；**DEC-007 议决落定（2026-08-09）**：R-1 独立 platform_admin 表 + 独立登录端点 / R-2 P0 只读展示 + SSH 人工 / R-7 ops_admin 仅看聚合数据 / R-8 独立 token 前缀 PLATFORM_ / M4 采集层先行落地，R-3/R-4 留待 P1/P3。
> 26. **DOC-086 登记**（2026-08-09，**同号异题：main 线**——与 develop 线后台管理端专题共用 DOC-086/doing/83 编号，文件名可区分）：服务降级监控与告警设计登记（BUG-TTS-01 事故复盘：CosyVoice 主引擎 100% 失败静默降级 edge-tts 长期运行无告警）——方案与 SPEC 单一事实源落 `design/doing/83_服务降级监控与告警设计.md`：**TTS 降级事件指标** `tts_degraded_events_total{direction="cosyvoice->edge_tts"}`（独立 Metrics 实例适配单 label 结构，判定 engine≠首选且非 retried）+ **LLM 主备切换指标零改动复用**（`ResilientChatModel` 已有 `mindsafe.llm.model_fallback{from,to}`，仅补规则）+ **alert-rules 新增 3 条**（TtsPrimaryEngineDegraded 成功计数推导 / TtsDegradeRatioHigh 降级率 30% / LlmPrimaryFailing 引用 `mindsafe_llm_model_fallback_total`）+ 生产部署 monitoring 栈（.env 补 WECOM_* 4 项 + GRAFANA_PASSWORD）+ 降级演练（断 DASHSCOPE key → 指标 +1 → 企微 ≤5 分钟触达）；ticket OPS-MON-001~006 见 §三十，验收标准 AC-1~8。

---

## 二十九、Browser Agent Web 界面自动化遍历测试（2026-08-09）

> 登记说明：本专题承接 design/05 §8.6 R-4（Playwright 预留态登记，DOC-082），落地真实浏览器级 UI 自动化遍历。方案与提示词单一事实源：`design/doing/82_BrowserAgent三端Web界面自动化遍历测试设计.md`（doing 子文档，编号 82，开发期状态）。

| Ticket | 内容 | 范围 | 状态 |
|--------|------|------|------|
| UI-TEST-001 | 测试设计文档生成（doing/82：30 场景案例 + 提示词 + 问题登记规范 + 修复闭环） | 全量 | ✅ 本次完成（2026-08-09） |
| UI-TEST-002 | 环境与数据准备（test compose 起服 + init-school.sh + 账号矩阵 + 测试数据基线 + 静态基 线断言） | 环境 | ✅ 完成（UAT 环境账号矩阵/数据基线就绪） |
| UI-TEST-003 | 学生端遍历 S-01~10 + 问题登记 + 修复-部署-复测闭环至收敛 | 学生端 | ✅ 收敛（2026-08-10）：10 场景 9✅+1⚠️；3 问题全 VERIFIED（PIN 提示/PIN 6 位/a11y label） |
| UI-TEST-004 | 教师端遍历 T-01~08 + 问题登记 + 修复-部署-复测闭环至收敛 | 教师端 | ✅ 收敛（2026-08-10）：4✅+3⚠️+1⏭；P0（WS 推送）与 P2（低分率）VERIFIED；T-07 admin 专项登记受限项 |
| UI-TEST-005 | 家长端遍历 P-01~06 + 问题登记 + 修复-部署-复测闭环至收敛 | 家长端 | ✅ 收敛（2026-08-10）：3✅+3⚠️→复测 4/4 VERIFIED（410 语义/consent-status/文案）；数据污染已处理 |
| UI-TEST-006 | 联动场景 L-01~06 + 问题登记 + 修复-部署-复测闭环至收敛 | 三端联动 | ✅ 收敛（2026-08-09）：L-01~05 ✅ + L-06 ⚠️ 部分；6 项修复链（TENANT/LLM/UI/KB/AUDIT）闭环 |
| UI-TEST-007 | 汇总报告（reports/browser-test/SUMMARY.md）+ doing/82 合并归档（DOC-085） | 全量 | ✅ 汇总完成（2026-08-10）；归档随 DOC-087 |
| UI-TEST-008 | 对话窗口专项执行（C-01~07：假麦克风注入 + 服务级 ASR/TTS 真链路 + 唤醒/记忆/暖场/超时 全链路）→ ISSUES-对话专项.md → 修复-部署-复测循环 | 语音/对话 | ✅ 收敛（2026-08-09/10）：C-01~06 ✅/⚠️ + C-07 代码层 VERIFIED（单测）；音频注入受限项登记（C-04/C-07 真机补测） |
| UI-TEST-009 | 管理端遍历 A-01~A-17 + 修复闭环（design/15 §十 模板示例） | 管理端 | ⬜ 未排期（2026-08-13 台账修正：A 系列已随 UI-TEST-015 落地，本 ticket 不再单独执行） |
| UI-TEST-010 | 四端第二轮回归（design/15 §十 模板示例） | 全量 | ⬜ 未排期（2026-08-13 台账修正：实际执行拆分为 011~017 专项） |
| UI-TEST-011 | 学生端语音引擎专项（F-19~F-27 修复后：预加载/引擎就绪/唤醒近音/转写循环/冷却关窗） | 语音 | ✅ 执行完成（2026-08-10，报告 reports/browser-test/UI-TEST-011-voice-engine.md；2026-08-13 台账修正：原无 ticket 记录，报告已产出未登记） |
| UI-TEST-012 | 学生端第二轮回归 | 学生端 | ✅ 执行完成（2026-08-10，UI-TEST-012-student.md） |
| UI-TEST-013 | 教师端第二轮回归 | 教师端 | ✅ 执行完成（2026-08-10，UI-TEST-013-teacher.md） |
| UI-TEST-014 | 家长端第二轮回归 | 家长端 | ✅ 执行完成（2026-08-10，UI-TEST-014-parent.md） |
| UI-TEST-015 | 管理端遍历 A-01~A-17 + 修复闭环 | 管理端 | ✅ 执行完成（2026-08-10，UI-TEST-015-admin.md；A 系列全部落地） |
| UI-TEST-016 | 复测轮（修复后回归） | 全量 | ✅ 执行完成（2026-08-10，UI-TEST-016-retest.md） |
| UI-TEST-017 | 遗留修复验证 | 全量 | ✅ 执行完成（2026-08-12，UI-TEST-017-遗留修复.md） |

> 执行顺序：UI-TEST-002 → 003（学生端 S-01~10）→ 008（对话窗口 C-01~07）→ 004 → 005 → 006 → 007（UI-TEST-008 与 003 同批次优先，其问题并入学生端修复循环）；依赖：003~006 各自完成后立即触发修复-部署-复测闭环（3 轮上限），L 场景依赖 S/T/P 收敛后环境。

> 问题登记：各端问题清单落 `reports/browser-test/ISSUES-<端>.md`（BUG-<端>-<场景>-<序号> [P0-P3]），修复后状态流转 OPEN→FIXED→VERIFIED→REGRESSION；每端收敛定义 P0=0 且 P1=0 且 P2/P3 未关闭 ≤3，达 3 轮上限未收敛升级人工。

---

## 三十、服务降级监控与告警（2026-08-09）

> 登记说明：本专题承接 BUG-TTS-01 事故复盘（CosyVoice 主引擎 100% 失败静默降级 edge-tts 长期运行，无告警触达管理员）。方案与 SPEC 单一事实源：`design/doing/83_服务降级监控与告警设计.md`（doing 子文档，编号 83，开发期状态）。

| Ticket | 内容 | 范围 | 状态 |
|--------|------|------|------|
| OPS-MON-001 | doing/83 设计文档生成（方案 + SPEC：TTS 降级指标 / 复用 LLM 指标 / 3 条规则 / 部署 / 演练，AC-1~8） | 全量 | ✅ 本次完成（2026-08-09） |
| OPS-MON-002 | TTS 降级指标埋点（app.py 独立 Metrics 实例 + direction 标签 + test_app.py 用例） | tts-service | ✅ 实施完成（2026-08-09，89 pytest 全绿） |
| OPS-MON-003 | alert-rules 新增 3 条规则（TtsPrimaryEngineDegraded / TtsDegradeRatioHigh / LlmPrimaryFailing） | monitoring | ✅ 实施完成（2026-08-09，YAML 15 条验证通过；后 P1-06 补 2 条业务规则共 17 条） |
| OPS-MON-004 | 生产部署 monitoring 栈（.env 补 WECOM_* 4 项 + GRAFANA_PASSWORD → compose up） | 部署 | 🔒 冻结移交（2026-08-10 议决：从本专题解冻，与 OPS-MON-005 一并归口 **frozen/88 企微告警推送对接**统一管理，本专题不再跟踪）。已完结部分：监控栈 3 容器运行 + GRAFANA_PASSWORD 已配 + 17 条规则加载 + 业务告警企微群机器人 webhook 触达验证 SUCCESS；剩余：AlertManager 企微应用消息（WECOM_* 4 项真实凭证），解锁条件 = 企微自建应用凭证 |
| OPS-MON-005 | 降级演练 + 验证（断 DASHSCOPE key → 指标 +1 → 企微 ≤5 分钟触达 → 恢复） | 验证 | 🔒 冻结（frozen/88 企微告警推送对接：演练验收依赖 AlertManager 企微应用消息触达，凭证就绪后解冻执行） |
| OPS-MON-006 | 合并归档（最终态并入 01 平台管理后台 / 03 §8 监控运维·§5.2 平台表豁免·§5.3.1 平台账号 / 02 §6.6 平台级表 / 07 §2.8.1 计量定稿 → 归档 his/83 双文件，2026-08-09 DOC-095） | 全量 | ✅ 已完成（2026-08-09 DOC-095 首次归档；2026-08-10 回迁修正后实施全部完成（主键修复/V40/webhook 触达/冷却期 60）→ **最终归档 his/83_服务降级监控与告警设计**，实施态定稿 01/02/03/04，DESIGN-OVERVIEW 登记） |
| OPS-MON-007 | 降级事件检测器（30s 轮询指标增量 → degradation_events auto/恢复事件落库，last_value 防抖 + 跳过 manual 覆盖点 + SETNX 锁，AC-9；定义见降级监控文档 §3.5） | counseling-service monitoring | ✅ 实施完成（2026-08-09，6 用例全绿） |
| OPS-MON-008 | 告警采集器（60s 拉取 AlertManager → alert_events upsert + AlertService 同步，resolved 流转 + 30 天清理，AC-10；定义见降级监控文档 §3.6） | counseling-service monitoring | ✅ 实施完成（2026-08-09，8 用例全绿；缺口 3 补：30 天清理任务 cleanup 落库删除 resolved 超期 + 测试） |

> 执行顺序：OPS-MON-002 → 003 → 004 → 005 → 007 → 008 → 006（007 依赖 002/004，008 依赖 004；005 演练通过后 006 归档）；AC-6 演练为归档前置门禁。

---

## 三十一、后台管理端 AdminConsole ticket（2026-08-09，DOC-089 登记）

> 登记说明：doing/83 后台管理端方案（§13）的 29 个 ADMIN ticket **本表为唯一执行跟踪表**（状态/排期/归属）；AC 定义（验收标准断言）见设计文档 §13（唯一 AC 定义处，DRY）。跨专题依赖：P0-06/P1-07/P1-08 → OPS-MON-003/004/008；P2-01/P2-02 → OPS-MON-007。frontier：ADMIN-P0-01 与 OPS-MON-002 可立即启动。
> **P0 实施 backlog（2026-08-09 code-review 遗留，随 P1 批次处理）**：①平台登录防爆破（M3：/api/v1/platform/auth/login 为公开端点，需失败限流/锁定）②平台 token 存储评估（L1：localStorage → httpOnly cookie 长期方案）③探针并行探测（L3：串行最坏 24s）④平台初始账号引导（L4：V35 无种子账号，需引导脚本）⑤双轨收敛跟踪（L5：/api/v1/platform/** 业务 ADMIN 过渡权限，平台端点迁移完成后移除）。

| Ticket | 任务 | 归属 | 状态 |
|--------|------|------|------|
| ADMIN-P0-01 | platform_admin 表 + 实体 + 迁移（§6.8，R-6 忽略名单） | 后端 | ✅ 实施完成（2026-08-09，V35） |
| ADMIN-P0-02 | 平台登录端点 + 独立 JWT（PLATFORM_ 前缀）+ 四角色 | 后端 | ✅ 实施完成（2026-08-09，4 用例） |
| ADMIN-P0-03 | SecurityConfig 角色细化（PLATFORM_ 授权域，P0 过渡双轨） | 后端 | ✅ 实施完成（2026-08-09） |
| ADMIN-P0-04 | admin-web 脚手架 + 路由守卫 + 角色菜单 | 前端 | ✅ 实施完成（2026-08-09，9 用例全绿） |
| ADMIN-P0-05 | M2 服务拓扑（只读）+ service_health_snapshots | 后端 | ✅ 实施完成（2026-08-09，Probe 4 用例；缺口 3 补：探针并行探测） |
| ADMIN-P0-06 | 告警中心只读（AlertManager 直读，依赖 OPS-MON-003/004） | 后端 | ✅ 实施完成（2026-08-09，直读代理） |
| ADMIN-P0-07 | 审计日志查询（跨租户） | 后端 | ✅ 实施完成（2026-08-09，OpsController 5 用例） |
| ADMIN-P0-08 | P0 回归门禁（P0-01~07 全绿） | 全量 | ✅ 实施完成（2026-08-09，后端 BUILD SUCCESS + 前端 9 用例） |
| ADMIN-P1-01 | sys_config 注册表 + 变更留痕（HOT/RESTART 两级） | 后端 | ✅ 实施完成（2026-08-09，V36 + V38 种子 6 键 + 7 用例；缺口 4 补：种子数据防空壳配置面板） |
| ADMIN-P1-02 | M7 审核发布流（submit/review/状态机，三重门禁） | 后端 | ✅ 实施完成（2026-08-09，状态机 6 用例） |
| ADMIN-P1-03 | M7 门禁可视化 + safety-phrases 只读 | 后端 | ✅ 实施完成（2026-08-09，safety 只读端点） |
| ADMIN-P1-04 | M8 风险全景 + 时效监控（纯查询） | 后端 | ✅ 实施完成（2026-08-09，2 用例 + 2 端点；缺口 2 补：/risk/overdue 脱敏 DTO OverdueEntry，不含学生级标识（R-7）） |
| ADMIN-P1-05 | M8 逾期升级扩展（sla_escalation_log + 转派端点，复用 SlaEscalationScanner） | 后端 | ✅ 实施完成（2026-08-09，留痕 + X-Confirm 端点） |
| ADMIN-P1-06 | M8 业务指标埋点 + alert-rules 业务段（R-11） | 后端 | ✅ 实施完成（2026-08-09，gauge 4 项 + 业务规则 4 条共 17 条；缺口 1 补齐：激增/认领率规则） |
| ADMIN-P1-07 | M2 指标看板（完整，依赖 OPS-MON-003/004/008） | 后端 | ✅ 实施完成（2026-08-10 阻塞解除后补做：/api/v1/ops/metrics/query 白名单代理 Prometheus——MetricsQueryService，前缀白名单 + 单层 sum() 包裹，非白名单 403；5 用例全绿） |
| ADMIN-P1-08 | M2 告警中心完整（alert_events 消费 + ack） | 后端 | ✅ 实施完成（2026-08-10 补做：/api/v1/ops/alert-events 落库台账 + /api/v1/ops/alerts/{id}/ack（X-Confirm + reason，仅 ops/super SecurityConfig 强制，firing→ack 状态机 + 幂等）；OpsService 5 用例 + Controller 3 用例） |
| ADMIN-P1-09 | 前端 P1 页面组（八页） | 前端 | ✅ 实施完成（2026-08-10 补齐：指标看板 MetricsPage 10 指标卡 + 告警中心 AlertPage（台账/推送状态/ack 弹窗，仅 ops/super 可操作），共 8 页全交付；+2 页测试） |
| ADMIN-P1-10 | P1 回归门禁（P1-01~09 全绿） | 全量 | ✅ 实施完成（2026-08-09 首次；2026-08-10 P1-07/08/09 补齐后复核：后端 service 1037 + api 418 + admin-web 28 全绿，tsc OK，**无受阻项**） |
| ADMIN-P2-01 | M3 降级矩阵 + 手动切换（依赖 OPS-MON-007） | 后端 | ✅ 实施完成（2026-08-09，记录型切换，6 用例） |
| ADMIN-P2-02 | M3 事件时间线（消费 degradation_events） | 后端 | ✅ 实施完成（2026-08-09） |
| ADMIN-P2-03 | M9 知识库管理扩展 | 后端 | ✅ 实施完成（2026-08-09，平台统计） |
| ADMIN-P2-04 | M10 通知渠道统计 + 失败台账 + 触达策略 | 后端 | ✅ 实施完成（2026-08-09，渠道统计+脱敏台账+ChannelPage；触达策略配置化经 YAGNI 议决关闭——当前预警链路=站内+WS+企微告警，无多渠道分发点，改造待真实多通道需求） |
| ADMIN-P2-05 | M12 运营洞察 | 后端 | ✅ 实施完成（2026-08-09，质量/漏斗/健康度，3 用例） |
| ADMIN-P2-06 | 前端 P2 页面组（四页） | 前端 | ✅ 实施完成（2026-08-09，降级矩阵/知识库/通知渠道/运营洞察 4 页） |
| ADMIN-P2-07 | P2 回归门禁（P2-01~06 全绿） | 全量 | ✅ 实施完成（2026-08-09，后端 BUILD SUCCESS + 前端 9 用例 + tsc OK；记录型切换语义） |
| ADMIN-P3-01 | usage_events 采集层（M4 先行，幂等） | 后端 | ✅ 实施完成（2026-08-09，V37 + UsageCollector 双任务） |
| ADMIN-P3-02 | 用量报表（计量预览标注） | 前端 | ✅ 实施完成（2026-08-09，UsagePage + 合规页 CompliancePage；finance/audit 只读放行 H2 修复） |
| ADMIN-P3-03 | M11 合规视图 | 后端 | ✅ 实施完成（2026-08-09，/compliance/consent-stats） |
| ADMIN-P3-04 | P3 回归门禁（P3-01~03 全绿，冻结项不实施） | 全量 | ✅ 实施完成（2026-08-09，后端 BUILD SUCCESS + 前端 9 用例；计费/导出审批冻结未实施） |

---

## 三十二、无屏交互终端配置体系 ticket（2026-08-09，DOC-091 登记）

> 登记说明：doing/84 无屏交互终端配置体系（方案与 SPEC）的 CFG ticket **本表为唯一执行跟踪表**（状态/排期/归属）；AC 定义（验收标准断言 AC-84-01~28）见设计文档 §四~§八（唯一 AC 定义处，DRY）。跨专题依赖：CFG-008 → doing/83 M13 挂载点（ADMIN 系列排期）；CFG-011 → frozen/43 W-1 企业主体认证；CFG-012 → NST-HW-02 §3.6 二期。frontier：P1-B（CFG-008 admin-web M13 + CFG-009）待 doing/83 排期。

| Ticket | 任务 | 阶段 | 归属 | 状态 |
|--------|------|------|------|------|
| CFG-001 | device 域 4 表 + 设备上报/心跳端点（§六） | P0 | 后端 | ✅ 已实施（2026-08-09，4d39665，V39 + DeviceService/Controller） |
| CFG-002 | 扫码入口页（parent-h5 `/p/:v/:deviceCode` + 离线兜底 + 步骤条） | P0 | 前端 | ✅ 已实施（2026-08-09，4d39665） |
| CFG-003 | 配网引导层 + 回连检查轮询（复用原生 captive portal） | P0 | 前端 | ✅ 已实施（2026-08-09，4d39665） |
| CFG-004 | 设备绑定页 + 绑定验证码会话（语音播报） | P0 | 前后端 | ✅ 已实施（2026-08-09，4d39665） |
| CFG-005 | 二维码印制规范落地（机身铭牌 + 包装 300×300） | P0 | 产品/硬件 | ✅ 规范落地（DeviceCodeUtil 短码 + Luhn 校验，4d39665）；印制执行随硬件样机 |
| CFG-006 | 声纹录入引导页 + 编排 API | P1 | 前后端 | ✅ 已实施（2026-08-10，5146414：DeviceVoiceprintService Redis 状态机 + teacher-web 声纹编排） |
| CFG-007 | 设备信息与状态页（toB/toC 双视图） | P1 | 前端 | ✅ 已实施（2026-08-10：toB 详情 Drawer 5146414 + toC toc-devices 家庭视图 c71b3df；双视图完成） |
| CFG-008 | 管理台配置页（挂 doing/83 M13） | P1 | 前后端 | ✅ 已实施（2026-08-10：teacher-web DeviceManagement 5146414 + admin-web M13 DevicePage/平台域 4 端点 203c4d5；CFG-008 全量完成） |
| CFG-009 | 固件定制配网页（热点名/服务器地址/JSON API，可选） | P1 | 固件 | ❄️ 冻结移交（2026-08-10 DOC-102：74 C 类硬件/固件归口 frozen/73 §九 跟踪，当前专题不再跟踪；解冻条件=NST-HW-02 固件侧二期启动） |
| CFG-010 | toC 家长端配置引导（家庭/孩子归属 + 远程管理） | P2 | 前后端 | ✅ 已实施（2026-08-10 随 85 专题：扫码页 toC 绑定模式 + toc-devices 家庭视图 + 偏好管理 c71b3df/2b13356/c6bb2cc；CFG-010 完成） |
| CFG-011 | 小程序通道（scene 短码，前置 43 号 W-1） | P2 | 前端 | ❄️ 冻结移交（2026-08-11 DOC-105 归口 frozen/43 W-1，当前专题不再跟踪） |
| CFG-012 | L3 动态码 + L1 加密配网（Security 1 / WeXin-BLE-Provision） | P2 | 固件/后端 | ❄️ 冻结 |

> 执行顺序：P0（CFG-001 → 002 → 003 → 004 → 005）→ P1（006 → 007 → 008，009 可选）→ P2（010 → 011 → 012）；CFG-008 依赖 doing/83 M13 挂载点落地；归档门禁：P0 真机全链路验收（配网成功率 ≥90%）+ doing/84 合并归档（最终态并入 doing/74 与 12 号主文档）。

---

## 三十三、波波小伙伴 toC 家庭版 ticket（2026-08-10，DOC-100 解冻登记）

> 登记说明：doing/85 波波小伙伴 toC 家庭版（方案与 SPEC）的 TOC ticket **本表为唯一执行跟踪表**（状态/排期/归属）；AC 定义（验收标准断言 toC-AC-1~10）见设计文档 §五（唯一 AC 定义处，DRY）。跨专题依赖：TOC-003 → doing/84 设备管理 API（CFG-001~008 已交付）；TOC-008 → 家长端/老师端统一框架；TOC-009 → 立项评估（商业模式 + frozen/60 商用合规 + frozen/43 小程序化）。frontier：TOC-001（账号体系）可启动，前置 85 号立项决策确认。

| Ticket | 任务 | 前置 | 归属 | 状态 |
|--------|------|------|------|------|
| TOC-001 | toC 账号体系（手机号注册/登录，独立于校园体系） | 无 | ✅ 已实施（2026-08-10，9d82870：V42 + TocAuthService/Controller + parent-h5 登录页） | ⬜ 待排期 |
| TOC-002 | 家庭档案模型（多孩档案 CRUD + 数据隔离） | TOC-001 | ✅ 已实施（2026-08-10，9d82870：TocFamilyService 数据隔离 + parent-h5 档案页） | ⬜ 待排期 |
| TOC-003 | 设备绑定（复用 doing/84 设备管理 API + toC 绑定流程） | doing/84 相关交付 | ✅ 已实施（2026-08-10，c71b3df：TocDeviceService FAMILY 绑定 + parent-h5 设备页/扫码页联动） | ⬜ 待排期 |
| TOC-004 | 成长报告 toC 模板 | TOC-001 | ❄️ 冻结移交（2026-08-11 DOC-105 归口 frozen/89，解冻=toC 对话链路立项；当前专题不再跟踪） | ⬜ 待排期 |
| TOC-005 | 预警推送 toC 通道 | TOC-001 | ❄️ 冻结移交（2026-08-11 DOC-105 归口 frozen/89，同上） | ⬜ 待排期 |
| TOC-006 | 远程管理（音量/灯光/音色/偏好 + 设备状态） | TOC-003 | ✅ 软件侧已实施（c6bb2cc）；灯光/固件执行 ❄️ 冻结移交（DOC-105 归口 frozen/73 §九） | ✅ 软件侧完成 |
| TOC-007 | 隐私控制模块（查看/删除/关闭/使用时间） | TOC-001 | ✅ 已实施（2026-08-10，2b13356：TocPrivacyService 删除不可逆 + parent-h5 隐私页） | ⬜ 待排期 |
| TOC-008 | 二合一改造（家长端/老师端统一框架 + RBAC 数据范围） | TOC-001~007 | ✅ 验证通过（2026-08-10：DRY 断言成立——TocDeviceService 薄封装复用零重复；RBAC 数据范围——familyAccountId 全部取自 token 上下文） | ⬜ 待排期 |
| TOC-009 | toC 部署架构（云端 SaaS 多租户 或 家庭私有化方案） | 立项评估 | ✅ 云端 SaaS 隔离已落地（平台级表 + familyAccountId 数据隔离验证）；家庭私有化方案待文档化（85 §五 toC-AC-9） | ⬜ 待排期 |
| TOC-010 | toC 回归门禁（全量回归 + toB 零回归） | TOC-001~009 | ✅ 回归门禁通过（2026-08-10：后端全量 BUILD SUCCESS + parent-h5 185 全绿 + toB 零回归） | ⬜ 待排期 |

> 执行顺序：TOC-001 → 002 → 003（设备绑定，复用 doing/84）→ 004/005/007（可并行）→ 006 → 008 → 009（立项评估）→ 010（回归门禁）；归档门禁：TOC-001~010 全 ✅ + doing/85 合并归档（最终态并入 doing/74 与 12 号主文档）。

## 三十四、M3 运行时档位联动 ticket（2026-08-10，doing/87 登记）

> 登记说明：doing/87 M3 运行时档位联动（独立提升小专题，doing/86 验证项 5 剥离）——管理端手动切换"记录型"已上线（写 Redis 覆盖键 + manual 事件），本专题补齐运行时消费链路（tts/asr/ser 按覆盖键实际运行）。方案与 SPEC 单一事实源：`design/his/87_M3运行时档位联动_方案与SPEC.md`（AC-1~11 定义处，DRY；**已合并归档 2026-08-11 DOC-115**，最终态并入 03 §8.1）。跨专题关联：his/83 §5.3 M3（写侧已上线）；frozen/88（独立）。

| Ticket | 任务 | 归属 | 状态 |
|--------|------|------|------|
| RUNTIME-001 | tts 覆盖（tts_policy 读覆盖键 + fail-open + overridden-fallback 事件 + /health engine 字段 + pytest） | tts-service | ✅ 已实施（2026-08-11，9372844，AC-1/2/3/7/9） |
| RUNTIME-002 | voice 覆盖（请求时 ASR/SER 档位判定 + 未加载拒绝 + /health 档位字段 + pytest） | voice-service | ✅ 已实施（2026-08-11，9372844，AC-4/5/6/7/9） |
| RUNTIME-003 | 后端 override() 加 TTL 7 天 | counseling-service | ✅ 已实施（2026-08-11，9372844，AC-8） |
| RUNTIME-004 | compose/env 透传 REDIS_PASSWORD（tts/voice）+ .env.example 注释 | 部署 | ✅ 已实施（2026-08-11，9372844） |
| RUNTIME-005 | 联调验收（AC-1~11 全量 + 管理端矩阵一致性抽样） | 全量 | 🟡 部分通过（2026-08-11，9372844）：AC-1~9 ✅；AC-10 管理端矩阵一致性留部署后联调 |

> 执行顺序：001 → 002 → 003/004 → 005；归档门禁：AC-1~11 全通过 + doing/87 合并归档（最终态并入 his/83 §5.3 M3 实施态 / 04 部署 §语音微服务）。**归档已完成（2026-08-11，DOC-115，his/87）**：回归 tts 99 + voice 46+1 + 后端 1096+454 全绿；AC-10 待部署后联调闭合。

## 三十五、全项目深度审计 ticket（2026-08-11，doing/88 登记）

> 登记说明：独立审计 agent 五维度深度审计（架构/代码质量/工程化/团队协作/虚化度，总体 7.9/10）。问题清单单一事实源：`design/doing/88_全项目深度审计问题清单.md`（P1-01~P3-04 定义处，DRY）。已规划冻结项（frozen/73 HMAC、doing/87 覆盖键消费等）不登记本表。

| Ticket | 任务 | 归属 | 状态 |
|--------|------|------|------|
| AUDIT-DEEP-001 | 设备 token 过期校验 + 签名改造（P1-01：内嵌 exp 24h + HMAC/JWT + 单测） | counseling-service | ✅ feed6c8 |
| AUDIT-DEEP-002 | reportOnline serverUrl 加固（P1-02：首次注册禁匿名重写 + 签名更新 + pullConfig 认证） | counseling-service | ✅ feed6c8 |
| AUDIT-DEEP-003 | sys_config 运行时消费接线（P2-01：1-2 个 HOT 项真实消费） | counseling-service | ✅ feed6c8 |
| AUDIT-DEEP-004 | IGNORE_TABLES 文档同步（P2-02：03 §5.2 16 表 + 分类） | 文档 | ✅ feed6c8 |
| AUDIT-DEEP-005 | 降级矩阵注释统一（P2-03："记录型声明 + 覆盖键预留"） | counseling-service | ✅ feed6c8 |
| AUDIT-DEEP-006 | admin-web 页数台账修正（P2-04：25→17） | 文档 | ✅ feed6c8 |
| AUDIT-DEEP-007 | design/14 补建或改记（P2-05：DOC-098 引用悬空修复） | 文档 | ✅ feed6c8 |
| AUDIT-DEEP-008 | Prometheus 查询编码统一（P3-01：UriComponentsBuilder） | counseling-service | ✅ feed6c8 |
| AUDIT-DEEP-009 | TtsController engine 透传（P3-02：/health 字段对齐） | counseling-api | ✅ feed6c8 |
| AUDIT-DEEP-010 | language_mode 僵尸字段清理（P3-03） | tts-service | ✅ feed6c8 |
| AUDIT-DEEP-011 | 公开端点限流（P3-04：voiceprint/verify + device 端点） | counseling-api | ✅ feed6c8 |

> 执行顺序：001/002（P1 安全）→ 003 → 004~007（台账修复）→ 008~011；每批完成即回归。
> **全部闭环（2026-08-11，commit feed6c8 + 6951971）**：code-review 追加 P0-1（reportOnline 重签绕过）/P1-1（未绑定 serverUrl 改写）/P2-1（非法值回落）/P2-2（注释失实）/P3-1~P3-4 一并修复；回归 service 1093 + api 443 + ai 520 + tts 95 + voice 40 全绿；本专题已合并归档（DOC-111，his/88）。

## 三十六、审计遗留统一台账（2026-08-13，doing/96 + doing/97 合并登记）

> 登记说明：2026-08-13 归档合规复盘——doing/96（第七轮深度审计，DOC-122）与 doing/97（分块架构审计报告 00~12，曾越界归档已撤回至 doing/，见 audit-report-00 头部声明）的遗留问题统一登记管理；全部闭环并经项目负责人确认合并后，按 doing 工作流 归档。
> **2026-08-13 全量闭环登记（DOC-122）**：doing/96 F 系列（F-01/02/03/05）与 doing/97 AR-裁决2 实施完成、W-01~05 核查完成、AR-P1-1 核对关闭、AR-P2 清扫完成（F18/19/20/21/22 + F23 部分 + P2-1/3/4/6/8 + 板块11 P2-1），全量回归后端 BUILD SUCCESS + 前端 949/220/195/49 + Python 108/56 + shell 15 套件全绿；doing/96 归档 his/96、doing/97 归档 his/97。

### 36.1 doing/97 分块架构审计遗留（audit-report-00~12）

| 编号 | 事项 | 出处 | 状态 |
|------|------|------|------|
| AR-裁决2 | 提示词注入防护设计复核（对话侧/语义分类器无显式防护指令，需 design 层决策） | audit-report-02 P1-5 | ✅ 已实施（2026-08-13：SAF_001/SAF_002 模板增注入防护指令段「输入防护」章节，选项 A） |
| AR-裁决7 | 家长认证 filter 化（F13：permitAll + 手动校验机制缺口） | audit-report-01 F13（建议单独立项） | 🟡 挂账待立项（审计建议单独立项评估，勿混入本轮；N-003 冻结域边界） |
| AR-P1-1 | AdminConsole P1/P3 剩余项（R-3 配置热生效范围） | 板块05 执行登记 backlog | ✅ 核对关闭（2026-08-13：SysConfigService 已实现 HOT/RESTART 两级，RESTART 只读+重启指引；R-4 已核对通过） |
| AR-P1-2 | ConversationServiceImpl 依赖 24→21（≤16 目标未达，列 P2 重构候选） | 板块04 P1-2 | ✅ 评估维持（审计自备注“残留编排逻辑属合理编排器职责，不追求过拆”+ F7 结论“收益低于成本”，不强行拆分） |
| AR-P2 | P2 剩余项（板块05 已清扫 10 项，其余 backlog 留后续批次） | 各板块报告 §6 | ✅ 清扫完成（2026-08-13：F18 注释修正/F19 参数类型化/F20 Bearer 前缀收编/F21 存在性校验单点/F22 分层注释/F23 TocProfileController 测试补齐/板块03 P2-1 评估/P2-3 DTO/P2-4 callAsSystem 收敛/P2-6 手机号加密豁免核对/板块04 P2-5/P2-8 注释/板块10 P2-1 覆盖键收编/板块11 P2-1 凭据注释/板块12 P2-1 big.mp3 评估维持；板块07 P2-1/P2-2、板块08 P2-1、板块09 P2-1、design/09 P2-2/P2-3 已于 38 提交批次实施） |

### 36.2 doing/96 深度审计遗留（DOC-122）

| 编号 | 事项 | 状态 |
|------|------|------|
| F-01 | TS2322 VoiceLoginOverlay.tsx:165（ref 类型改 ReturnType<typeof setTimeout>，P1） | ✅ 已实施（2026-08-13，tsc 0 错） |
| F-02 | VitePWA 40 行死配置删除（已获用户确认 2026-08-12） | ✅ 已实施（2026-08-13：vite.config.js 配置块+import 删除，main.tsx 注释同步；pwa-192 图标保留供 apple-touch-icon） |
| F-03 | refresh-wheels.sh 失实脚本删除（已获用户确认 2026-08-12） | ✅ 已实施（2026-08-13：脚本删除 + Dockerfile/requirements-lite/design-04 三处引用同步） |
| F-05 | 模板 key 常量收编（EMO_001/TSK_004/SYS_001 引用 TemplateService 常量） | ✅ 已实施（2026-08-13：PromptTemplateService 新增 KEY_* 常量，PromptAssemblyService/PromptVersionService 引用） |
| W-01~05 | BACK-103 三源 / 设备端声纹 P0-5 / SMS 排期 / 测试数口径 / certbot cron | ✅ 核查完成（2026-08-13：W-01 测评冻结豁免；W-02 归口 frozen 跟踪待立项；W-03 SMS=logging 有意默认（frozen/61）；W-04 时点口径差异标注；W-05 文档指引人工配置待宿主确认） |
| DOC-122 | doing/96 问题清单登记 TASK-TRACKER + 归档 his/96 | ✅ 已登记（2026-08-13 闭环登记）+ 归档 his/96 |

### 36.3 流程纪律（2026-08-13 复盘固化）

- 审计/专题文档未全闭环一律不得写入 `design/his/`；必须先落 `design/doing/`，闭环后经项目负责人确认合并再归档
- 审计遗留问题（裁决/backlog/待核）必须在 TASK-TRACKER 有登记，禁止散落无跟踪

---

## 三十七、终端对话版本 · ESP32-S3 终端接入 ticket（2026-12-15，doing/100 登记；toC 家庭版）

> 登记说明：设计单一事实源 `design/doing/100_终端对话版本_ESP32-S3硬件接入方案与SPEC.md`（AC-TD-01~12 定义处，DRY）；本表仅跟踪执行状态。**D-01~D-08 待项目负责人拍板后启动实施**（见 doing/100 §九）。原 toB 设计（bound_tenant_id / 声纹识别/录入 / voice-service embedding）已随范围纠正撤出，不再实施。

| Ticket | 任务 | 归属 | 状态 |
|--------|------|------|------|
| TD-001 | 设计拍板 D-01~D-08（仅 toC 范围/协议/虚拟 TOC 租户模型/同意口径/孩子身份方式/V50 审批/固件仓与触发方式/TOC-004·005 是否解冻） | 项目负责人 | ✅ 已拍板（2026-12-15「按推荐执行」：D-01 仅 toC / D-02 REST+SSE / D-03 虚拟 TOC 租户+影子用户 / D-04 自动留痕同意 / D-05 屏幕选孩子无声纹 / D-06 批准 V50 / D-07 本仓+按键说话 / D-08 保持冻结） |
| TD-002 | Phase 0 硬件点亮：刷官方 xiaozhi 固件（lichuang-dev）验证屏/触/麦/喇叭/WiFi + 安装 ESP-IDF 5.4 | 项目负责人 | 🟡 ESP-IDF 5.4.5 已安装（2026-12-20 授权，`~/esp/esp-idf` + `~/.espressif`）；官方 xiaozhi 固件点亮与真机串口验证待连接板卡（HW-008/009/012） |
| TD-003 | V50 迁移：`public.tenants` 插入保留租户 TOC（固定 UUID/active）+ rollback；验证 `EntitlementFilter` 判 STANDARD（含 voice_input） | 后端 | ✅ 已实施并远程验证（V50__toc_platform_tenant.sql + rollback + TocTenant 常量；2026-12-19 远程 UAT 空库 Flyway V1→V50 成功，`public.tenants` 含 `TOC/active`；TOC 孩子会话/对话/权益链路模拟器验证通过） |
| TD-004 | `TocChildIdentityService`：孩子档案 create/update/delete 同步影子 users（user_id=profileId, tenant=TOC, 昵称/性别/年龄→年级）+ 监护人同意记录（consent_records, guardian_consent）+ 存量 ensure 幂等 | 后端 | ✅ 已实施（TocChildIdentityService + TocFamilyService 联动 + 单测 TocChildIdentityServiceTest） |
| TD-005 | `TocDataEraser` 隐私删除扩展：删除档案/隐私控制删除全部数据时清除 toC 对话数据（会话/摘要/风险/画像/记忆/同意/影子用户）+ 单测/集成测试 | 后端 | ✅ 已实施 + 远程模拟器验证（TocDataEraser + TocFamilyService/TocPrivacyService 调用 + TocDataEraserTest/TocPrivacyServiceTest；2026-12-19 远程隐私删除后账号 DISABLED/档案擦除/设备解绑/孩子会话被拒/config pull 不再下发 children 验证通过） |
| TD-006 | `POST /api/v1/device/dialogue/session`（设备 token→FAMILY 绑定→孩子归属校验→2h accessToken）+ `POST /api/v1/device/report/renew`（HMAC 续期）+ `config/pull` 扩展 children/defaultProfileId | 后端 | ✅ 已实施 + 远程验证（DeviceDialogueController/DeviceDialogueService + DeviceService.pullConfig/renewCredentials + RouteCatalog/限流 + 单测；2026-12-19 远程模拟器验证 session/config pull/HMAC renew 轮换/旧 token 失效/跨家庭拒绝均通过；另修复 `JwtTokenProvider` tenantId=null NPE） |
| TD-007 | 既有 toC 缺口修复：parent-h5 绑定验证码展示/带入（G-9）+ 音色选项对齐 VALID_PERSONAS（G-7）+ 前端测试更新 | 前端 | ✅ 已实施（toc-devices 音色选项/默认值；device/index.tsx 展示并带入验证码；parent-h5 219 测试全绿 + tsc 通过）。**2026-12-19 全流程补强**：toc-devices「绑定新设备」手动输入 11 位设备码（Luhn mod-32 校验）+ 去占位 `SCAN`；device 页 toC 模式跳过配网直达绑定并改走 `createTocBindCode`（原误用校园 `createBindCode`）+ 完成步骤修正；toc-profiles 增加性别字段与「终端设备/隐私控制」导航；verify 页增加波波小伙伴家庭版入口；toC 401 刷新走 refreshToken 且失败跳 `/parent/toc/login`；toc-privacy 删除后清理会话；parent-h5 测试 233 全绿 + tsc + 生产构建通过（含 doing/102 成长观察页） |
| TD-008 | 固件 MVP（`firmware/esp32-terminal/`）：板级初始化/配网/device link/孩子选择/session/录音 WAV/analyze/chat SSE/TTS MP3 播放/LVGL 状态页 | 固件 | ✅ 代码与首次编译完成（2026-12-20，DOC-134）：复用官方 BSP `esp32_s3_szp.c/.h` + `format_wav.h` + esp-audio-player；HW-001~007 全部实施（流式分句 TTS 队列/全角标点/休息态锁输入/中文字体+中文 UI/deviceCode 页/事件补全/通信健壮性）；修复 `esp_http_client_perform` 响应捕获为空、16KB JSON 栈缓冲、WiFi 重入、emotionTag 映射等缺陷；ESP-IDF 5.4.5 `idf.py build` 通过（app 1,630,736 B / 4MB 61% 余量，merged-bin 0x710000 B，0 工程 warning）；宿主单测 63 checks、设备码脚本 8/8；**真机录音/播放/E2E 待连接硬件** |
| TD-009 | 联调与测试：设备模拟脚本 + 真机 E2E-01~13 + toB 零回归 + 测试报告 | 全量 | 🟡 部分完成（后端全量单测 **2631** 全绿（2026-12-20 发布就绪加固后）、parent-h5 **233** + tsc + 构建全绿；**2026-12-20 `tests/e2e/toc-device-sim.py --wav` 在远程 UAT（https://yun.gxjugu.com）PASS=64 FAIL=0**（注册/refresh/档案校验/设备上线绑定/偏好/多孩选择/跨家庭隔离/voice WAV 真实 ASR/dialogue session/SSE/TTS/成长观察评估/趋势/周报/mode/RED 风险/签名续期防重放/隐私删除后令牌失效、偏好与 Redis 清理）；真实 DeepSeek 回复已复测通过；voice-service 已启动 healthy 并补测；真机 E2E-01~13 随 doing/101 暂缓；**2026-12-20 固件宿主单测 63 checks + 设备码脚本测试 8/8 + 首次编译通过（DOC-134）；真机 E2E-01~13 待连接硬件执行**） |
| TD-010 | 发布（试点）：服务端发布（V50+后端+parent-h5）+ 固件版本冻结/刷机 + 家庭现场 SOP | 全量 | 🟡 远程 UAT 已部署（2026-12-19：远程服务器 `/guju/mindsafe` 独立项目 `mindsafe` 新库 V1→V50、backend/tts/parent-h5 上线、nginx 仅恢复 `/api/`+`/parent/` 片段；模拟器 35/35（Phase A）；**Phase B 服务端于 2026-12-19 部署远程 UAT，模拟器 PASS=46 FAIL=0（报告 `reports/toc-phase-b-2026-12-19.md`）**；真实 DeepSeek 对话已复测通过；未完成：生产数据未恢复（生产仍下线）、固件发布随 doing/101 暂缓；**2026-12-20 发布就绪加固（TOC-UP-007/DOC-133）：backend 重建 healthy、voice-service 启动 healthy 并实测 `/voice/analyze` 真实 ASR/SER、增强模拟器 PASS=64 FAIL=0、TOC 测试数据与 Redis/偏好残留清零；CI 两项既有失败已于 2026-12-20 授权修复并 CI 全绿（DOC-135：ubuntu-24.04 固定 + torch 2.10.0+cpu + frontend overrides + 镜像源 ARG；run 50627655671），短信与加密门禁待负责人决策**；**2026-12-20 固件全面实施（DOC-134）：HW-001~007/010/011 完成，ESP-IDF 5.4.5 首次编译通过、app 1,630,736 B、merged-binary 0x710000 B；真机 HW-008/009/012 与 E2E-01~13 待连接硬件** |

> 执行顺序：TD-001 → TD-002（可与 TD-003~007 并行）→ TD-003/004/005/006/007 → TD-008 → TD-009 → TD-010。TOC-004 成长报告 / TOC-005 家长风险推送保持冻结（D-08）。
> **2026-12-19 调整**：项目负责人指示硬件终端部分作为后续待办暂缓实施 → 设计/手册落入 `design/doing/101_硬件终端_ESP32-S3_后续实施待办与执行手册.md`（DOC-130），tickets 登记见 §三十八；本次主线为**服务端 toC 全流程开发完善 + 远程服务器部署测试**（不在本机部署测试环境）。
> **2026-12-19 服务端 toC 全流程完善批次 1（已实施）**：后端——`TocAuthService` 接入统一 SmsService（SMS_PROVIDER=logging 时 prod 亦回显验证码，对齐 TOC-GATE-001；aliyun 不回显；短信号失败不占冷却键）+ 手机号解密/脱敏收敛（TocAuthController/Provider/TocPrivacyService）+ `TocAuthProvider` 签发 refreshToken（401 自动刷新闭环）；`TocChildIdentityService` 改用 `UserMapper.updateTocShadowProfile` 显式 SET 支持性别置空（原 updateById NOT_NULL 跳过）；`TocDeviceService` 新增 requireFamilyDevice + bind profileId 归属校验；`TocPreferenceController` 读写前校验家庭设备归属（防跨家庭偏好投毒）；CORS 放行 X-Confirm/X-Device-Token；后端全量单测 2551 全绿。设备模拟器 `tests/e2e/toc-device-sim.py` 新增（含跨家庭隔离断言）。

---

## 三十八、硬件终端 · ESP32-S3 后续实施待办 ticket（2026-12-19 登记，2026-12-20 启动实施；DOC-134）

> 登记说明：设计/执行手册单一事实源 `design/doing/101_硬件终端_ESP32-S3_后续实施待办与执行手册.md`（DOC-130）；验收 AC-TD-01~12 / E2E-01~13 定义沿用 doing/100。**2026-12-20 项目负责人指令「全面实施 doing/100」并授权 ESP-IDF 安装（红线 #5）**；除真机项外已完成，剩余待连接硬件。

| Ticket | 任务 | 优先级 | 状态 |
|--------|------|--------|------|
| HW-001 | SSE 流式分句 TTS 队列（token 回调抽句→队列→播放任务） | P0 | ✅ 已完成（2026-12-20，DOC-134：sentence_splitter + tts_player 播放任务） |
| HW-002 | 分句标点修复（全角 `！？；`、误切 `、`、≥6 字合并短句） | P0 | ✅ 已完成（宿主单测 8 组分句用例覆盖） |
| HW-003 | `usage_limit` 休息态禁用录音输入（AC-TD-09） | P0 | ✅ 已完成（休息锁+次日 CST/重启解锁+引导语 TTS；待真机 E2E-08） |
| HW-004 | 中文字体（LVGL 子集）+ 中文 UI 文案 | P0 | ✅ 已完成（Noto Sans SC OFL 16px 1bpp 6,897 字符 + 全中文 UI；覆盖校验通过） |
| HW-005 | 未绑定页显示 deviceCode + 绑定入口联动 | P0 | ✅ 已完成（未绑定页展示 11 位设备码+家长端绑定指引；无档案/多孩选择/翻页） |
| HW-006 | SSE 事件补全（usage_warning/error/risk hug 音量/TTS 重试） | P1 | ✅ 已完成（事件处理 + TTS 重试 1 次 + risk hug 压音量/不显示 content） |
| HW-007 | 通信健壮性（config pull 401 renew、心跳失败、SSE 读退出） | P1 | ✅ 已完成（另修复 perform 响应捕获为空/栈缓冲/WiFi 重入/emotionTag 映射等） |
| HW-008 | 录音格式/通道真机验证（`raw[3*i]` / 位宽） | 真机 | ⏳ 待连接硬件 |
| HW-009 | 播放链路真机验证（tts.mp3/PA/采样率切回） | 真机 | ⏳ 待连接硬件 |
| HW-010 | 安装 ESP-IDF 5.4（红线 #5 授权） | 阻塞 | ✅ 已完成（2026-12-20 授权安装 v5.4.5 到 ~/esp/esp-idf） |
| HW-011 | 首次编译 / menuconfig / deviceCode 生成（DeviceCodeUtil） | 阻塞 | ✅ 已完成（gen-device-code.py + 8/8；idf.py build 通过 app 1,630,736 B；merged-binary 0x710000 B） |
| HW-012 | 烧录 + 真机 E2E-01~13（依赖服务端远程环境） | 联调 | ⏳ 待连接硬件 |
| HW-013 | 固件冻结 / merged-binary / 刷机 SOP | 发布 | 🟡 部分（merged-binary 已生成+SOP 已文档化；待 HW-012 后冻结） |

> 执行顺序：HW-010（授权安装）→ HW-001~007 → HW-011 → HW-008/009 真机验证 → HW-012（联调 E2E）→ HW-013（发布）。详见 doing/101 §3 执行手册与 `reports/hardware-terminal-implementation-2026-12-20.md`。

---

## 三十九、toC 儿童陪伴聊天助手升级 ticket（2026-12-19 登记；DOC-131；专题 2026-12-26 合并归档 DOC-149）

> 登记说明：设计/SPEC 已合并归档至 `design/his/102_toC儿童陪伴聊天助手_升级方案与SPEC.md`（2026-12-26，DOC-149；原 `design/doing/102...`；AC-COMP-01~08 定义处保留于归档件），主文档最终态见 01/02/03/05/06/07/08/09/10/12/13/15；本表仅跟踪执行状态。**项目负责人 2026-12-19 指令**：toC 从心理陪伴助手升级为儿童陪伴聊天助手（不显性心理评估，聊天中自然收集信息转化为心理评估结果，不同等级不同处置/预警，儿童输出合规）；toB 保持不变（仅 `tenantId=TOC` 分支）。原 D-08 对 TOC-004/005 的冻结口径在 toC 评估/预警范围内由本专题承接（本专题仅摘要级、非医疗诊断；full 周报/推送渠道扩展归 Phase B 与负责人决策）。

| Ticket | 任务 | 归属 | 状态 |
|--------|------|------|------|
| TOC-UP-001 | `TOC_001` 儿童陪伴提示词模板 + PromptVersion/TemplateMatrix 注册（矩阵 14→15）+ `PromptAssemblyService` TOC 分支（不注入 CBT、cbt_gate 覆盖）+ `ConfidentialityNotice.forTocGrade` + `SAF_002` 儿童陪伴合规项 + 单测 | 后端 | ✅ 已实施（2026-12-19；PromptAssemblyServiceTest TOC 分支；toB 零回归） |
| TOC-UP-002 | `TocAssessmentService` 成长观察评估（L0~L4 规则聚合 + 5 维度 + 建议/预警/免责声明；无原始对话、无 schema 变更）+ `TocAssessmentController` `GET /api/v1/toc/profiles/{profileId}/assessment` + 归属校验 + 单测 | 后端 | ✅ 已实施（2026-12-19；TocAssessmentServiceTest/TocAssessmentControllerTest；远程模拟器验证） |
| TOC-UP-003 | `TocGuardianAlertService`（仅 TOC ORANGE/RED、SmsService 泛化文案、Redis 1h 去重、fail-open 不阻断）+ `ConversationRiskProcessor.persistRiskEvent` 接线 + 单测 | 后端 | ✅ 已实施（2026-12-19；TocGuardianAlertServiceTest/ConversationRiskProcessorTest；生产真实风险触发待人工验证） |
| TOC-UP-004 | parent-h5「成长观察」页（`/toc/assessment`）+ 档案页入口 + 端点常量/服务 + 测试 | 前端 | ✅ 已实施（2026-12-19；TocAssessmentPage 测试；parent-h5 233 全绿 + tsc + build） |
| TOC-UP-005 | `tests/e2e/toc-device-sim.py` 增加评估/跨家庭断言 + 本地全量回归 + 远程 UAT 部署复测 | 全量 | ✅ 已完成（2026-12-19；远程 https://yun.gxjugu.com PASS=35 FAIL=0；有效 DeepSeek Key 已安全写入远程 `.env` 并复测真实模型回复通过） |
| TOC-UP-006 | Phase B：会话级 toC LLM 观察提炼（非临床信号）、周/月成长报告完整模板、知识/歌唱显性模式、家长预警渠道完善（aliyun 专用短信模板）、固件文案适配（并入 doing/101） | 全量 | ✅ 服务端已完成（2026-12-19，DOC-132：AUX_TOC_001 观察提炼 + trends/周报接口 + mode 服务端入口 + sendGuardianAlert 专用模板配置 + 隐私/超时/通知链路修复；后端 2600 全绿、远程模拟器 PASS=46；固件文案/前端展示已由 TOC-UP-008 补齐（2026-12-20）；阿里云真实凭证仍待后续） |
| TOC-UP-007 | 发布就绪加固：2C 服务端深度审计、认证/隐私擦除/偏好隔离/设备签名/评估误报/入参校验修复、多场景模拟与硬件联调契约准备 | 服务端+测试 | ✅ 已完成（2026-12-20，DOC-133：12 类问题闭环；后端 2631 单测全绿；远程 UAT 模拟器 PASS=64 FAIL=0（含真实 WAV ASR/多孩/令牌失效/偏好清理/续期防重放）；voice-service healthy；报告 `reports/toc-release-readiness-2026-12-20.md`；剩余 CI/短信/加密/前端/固件门禁已登记） |
| TOC-UP-008 | parent-h5 成长观察趋势/周报展示：`tocAssessmentWeekly` 端点/类型/服务 + 成长观察页展示近 4 周变化（周对比/4 周桶/30 天月报/观察条数）与本周成长周报（周期/highlights/兴趣演变），周报失败局部降级 + 测试 | 前端（parent-h5） | ✅ 已完成（2026-12-20，DOC-136：parent-h5 28 文件 236 测试 + tsc + build 全绿；`reports/toc-parent-trends-weekly-2026-12-20.md`） |
| TOC-UP-009 | OpenAPI 契约快照刷新：隔离临时环境由真实控制器生成最新快照（补齐 ToC/设备等端点）+ 前端防过期断言 + 真实控制器覆盖验证 | 契约/前端 student-h5 | ✅ 已完成（2026-12-20，DOC-137：121 paths/93 schemas → 192 paths/139 schemas（+71/-0）；`ContractOpenApiIT` 以 `mvn -o` 离线 5/5；student-h5 78 文件 976 测试 + tsc 全绿；`reports/openapi-snapshot-refresh-2026-12-20.md`） |
| TOC-UP-010 | toC 设备偏好面板缺陷修复：加载已保存偏好、区分无偏好/加载失败、防迟到 GET 与旧保存响应污染、同设备保存串行化与草稿锁定 | 前端（parent-h5） | ✅ 已完成（2026-12-20，DOC-138：定向 43 + 全量 28 文件 247 测试 + tsc + build 全绿；隔离副本 mktemp 验证；`reports/toc-preference-panel-fix-2026-12-20.md`） |
| TOC-UP-011 | toC 隐私控制页删除后流程修复：成功跳转登录页、隐藏删除入口、跳转/清理异常不误报删除失败并可重试；保留二次确认与删除失败保护 | 前端（parent-h5） | ✅ 已完成（2026-12-20，DOC-139：定向 46 + 全量 28 文件 250 测试 + tsc + build 全绿；隔离副本 mktemp 完全 mock；`reports/toc-privacy-post-delete-navigation-2026-12-20.md`） |
| TOC-UP-012 | 家长端情绪周报页缺陷修复：多孩子切换请求序号防串孩、切换/失败清理旧周报、无绑定孩子空态显示、同孩子点击不重复请求 | 前端（parent-h5） | ✅ 已完成（2026-12-21，DOC-140：定向 15 + 全量 28 文件 254 测试 + tsc + build 全绿；隔离副本 mktemp 红→绿；`reports/toc-report-child-switch-race-2026-12-21.md`） |
| TOC-UP-013 | 家长端同意管理页缺陷修复：切换孩子授权状态请求序号防迟到覆盖/提前结束加载、切换孩子重置二次确认、同孩子点击不重复选择 | 前端（parent-h5） | ✅ 已完成（2026-12-21，DOC-141：定向 20 + 全量 28 文件 257 测试 + tsc + build 全绿；隔离副本 mktemp 完全 mock 红→绿；`reports/toc-consent-child-switch-state-2026-12-21.md`） |
| TOC-UP-014 | toC 登录页并发提交防护：验证码发送在途锁与倒计时定时器清理、登录/注册共享在途锁与按钮禁用 | 前端（parent-h5） | ✅ 已完成（2026-12-21，DOC-142：定向 49 + 全量 28 文件 260 测试 + tsc + build 全绿；隔离副本 mktemp 完全 mock 红→绿；`reports/toc-login-concurrent-submit-2026-12-21.md`） |
| TOC-UP-015 | toC 孩子档案清空可选字段不持久化修复：前端清空显式提交 null + 后端 `updateProfileFields` 显式 SET 允许置 null（WHERE 带 family_account_id） | 后端+前端（parent-h5） | ✅ 已完成（2026-12-26，DOC-143：后端全量 2633 测试 + parent-h5 全量 28 文件 261 测试 + tsc + build 全绿；隔离副本 mktemp 红→绿；`reports/toc-profile-clear-fields-2026-12-26.md`） |
| TOC-UP-016 | toC 档案页保存/删除并发与过期编辑态修复：保存/删除在途锁与禁用、删除编辑中档案重置编辑态、列表加载请求序号 | 前端（parent-h5） | ✅ 已完成（2026-12-26，DOC-144：定向 53 + parent-h5 全量 28 文件 264 测试 + tsc + build 全绿；隔离副本 mktemp 完全 mock 红→绿；`reports/toc-profile-concurrency-guards-2026-12-26.md`） |
| TEST-ISO-001 | shell 单测固定 `/tmp` 路径治理：4 个脚本改用 `mktemp` + trap 隔离日志/探针并清理本轮自建临时文件 | 测试脚本 | ✅ 已完成（2026-12-26，DOC-145：隔离副本原样运行 4/4 通过、固定 `/tmp` 路径运行前后均 ABSENT；`reports/test-shell-isolation-hardening-2026-12-26.md`） |
| COMP-AUDIT-001 | 合规核对：删除权定时清理任务（调度/180&365/撤回优先清理/V47 审计/单测 + 过时说明更正）与 AI 生成内容标识多端现状核对 | 合规核对（只读+说明更正） | ✅ 技术核对完成（2026-12-26，DOC-146：后端 2633 测试通过；真实 DB 调度落库/非撤回留存口径待确认；AI 标识文案/位置待负责人/法务决策红线 #7；`reports/compliance-retention-and-ai-label-audit-2026-12-26.md`） |
| COMM-READY-001 | 全项目商用准备评估与基线：隔离副本基线实跑 + 分域差距/阻塞/验收/人日/关键路径报告 | 评估+本地验证 | ✅ 本轮完成（2026-12-26，DOC-147：后端 2633 / 四端 1525 / shell 17/17 / voice 56+1skip / 固件 63 checks；tts 缺 dashscope 9 failed、Docker 不可用；`reports/commercial-readiness-2026-12-26.md`；外部阻塞待负责人/外部处理；后续 TOC-UP-017 后 parent-h5 266 / 四端 1527） |
| TOC-UP-017 | toC 设备页解绑并发与列表刷新竞态修复：解绑在途锁/解绑中状态/清旧错误、设备列表请求序号 | 前端（parent-h5） | ✅ 已完成（2026-12-26，DOC-148：定向 55 + parent-h5 全量 28 文件 266 测试 + tsc + build 全绿；隔离副本 mktemp 完全 mock 红→绿；`reports/toc-device-unbind-concurrency-2026-12-26.md`） |
| DOING-CLEANUP-001 | design/doing 专题核对：doing/102 合并归档 + 主文档最终态同步；doing/100/101 硬件阻塞保留报告 | 设计文档/清理 | ✅ 本轮完成（2026-12-26，DOC-149：`reports/doing-cleanup-2026-12-26.md`；design/his/102 归档；design/doing 保留 100/101；无源码变更） |
| TOC-UP-018 | toC 隐私控制页删除并发与取消防重入：删除在途同步锁，删除中禁用取消/确认 | 前端（parent-h5） | ✅ 已完成（2026-12-26，DOC-150：定向 56 + parent-h5 全量 269 测试 + tsc + lint + build 全绿；隔离副本 mktemp 完全 mock 红→绿；`reports/toc-privacy-delete-concurrency-2026-12-26.md`） |
| TOC-UP-019 | toC 成长观察页切换孩子/卸载请求竞态：加载请求序号保护数据/错误/加载态/周报降级，无 profileId 清旧数据 | 前端（parent-h5） | ✅ 已完成（2026-12-26，DOC-151：定向 6 + parent-h5 全量 269 测试 + tsc + lint + build 全绿；隔离副本 mktemp 完全 mock 红→绿；`reports/toc-assessment-route-race-2026-12-26.md`） |
| TOC-UP-020 | 设备绑定提交并发与验证码竞态：toC/校园绑定在途锁/按钮禁用/清旧错误、验证码生成取消保护/旧码重置 | 前端（parent-h5） | ✅ 已完成（2026-12-26，DOC-152：定向 11 + parent-h5 全量 269 测试 + tsc + lint + build 全绿；隔离副本 mktemp 完全 mock 红→绿；`reports/toc-device-bind-concurrency-2026-12-26.md`） |
| TOC-COMM-001 | toC 商用发布推进报告：TOC-UP-001~020 完成度、本地修复收口、外部门禁与下一步 | 报告/推进 | ✅ 本轮完成（2026-12-26，DOC-153：`reports/toc-commercial-release-push-2026-12-26.md`；外部门禁待负责人/法务/外部） |
| TOC-UP-021 | 后端 toC 设备偏好清空可选字段不持久化修复：`DevicePreferenceMapper.updatePreferenceFields` 显式 SET 允许置 null（WHERE 带 pref_id+family_account_id+device_code） | 后端 | ✅ 已完成（2026-12-26，DOC-154：后端全量 2634 测试 0 failures/2 skipped；隔离副本 mktemp 红→绿；`reports/toc-preference-clear-fields-2026-12-26.md`） |
| TOC-UP-022 | parent-h5 toC 档案年龄前端校验：`validateTocAge` 空值允许、非整数/越界报错不提交，避免 NaN 静默置 null | 前端（parent-h5） | ✅ 已完成（2026-12-26，DOC-155：定向 69 + parent-h5 全量 28 文件 274 测试 + tsc + lint + build 全绿；隔离副本 mktemp 红→绿；`reports/toc-profile-age-validation-2026-12-26.md`） |
| TOC-UP-023 | parent-h5 toC 档案昵称/兴趣长度前端校验：昵称≤50、兴趣≤500 对齐后端，超长提示且不提交 | 前端（parent-h5） | ✅ 已完成（2026-12-26，DOC-156：定向 75 + parent-h5 全量 28 文件 280 测试 + tsc + lint + build 全绿；隔离副本 mktemp 红→绿；`reports/toc-profile-field-limits-2026-12-26.md`） |
| TOC-UP-024 | parent-h5 toC 设备页解绑后关闭该设备偏好面板并失效在途偏好请求/状态 | 前端（parent-h5） | ✅ 已完成（2026-12-26，DOC-157：定向 75 + parent-h5 全量 28 文件 280 测试 + tsc + lint + build 全绿；隔离副本 mktemp 红→绿；`reports/toc-unbind-pref-panel-reset-2026-12-26.md`） |
| TOC-UP-025 | 后端 toC 设备偏好并发首次保存唯一约束冲突修复：insert 撞 uk_device_prefs_family 回查并发行并转显式 SET 更新 | 后端 | ✅ 已完成（2026-12-26，DOC-160：定向 10 + 后端全量 2639 测试 0 failures/0 errors/0 skipped；隔离副本红→绿；`reports/toc-preference-upsert-race-2026-12-26.md`） |
| TOC-UP-026 | 后端 toC 档案更新年龄精确整数校验：拒绝小数截断与整数溢出回绕，保持 1-18 范围 | 后端 | ✅ 已完成（2026-12-26，DOC-161：定向 11 + 后端全量 2639 测试；隔离副本红→绿；`reports/toc-profile-age-exact-integer-2026-12-26.md`） |
| TOC-UP-027 | 设备恢复出厂显式清空 server_url：`DeviceMapper.resetFactoryState` 显式 SET server_url=NULL | 后端（设备域） | ✅ 已完成（2026-12-26，DOC-162：定向 27 + 后端全量 2639 测试；隔离副本红→绿；`reports/toc-device-factory-reset-2026-12-26.md`） |
| TOC-UP-028 | toC 验证码发送 Redis 原子冷却键：setIfAbsent 抢占 60s 冷却，失败/异常释放并记录日志 | 后端 | ✅ 已完成（2026-12-26，DOC-163：定向 17 + 后端全量 2639 测试；隔离副本红→绿；`reports/toc-auth-send-code-cooldown-2026-12-26.md`） |
| TOC-UP-029 | parent-h5 成长观察缺少 profileId 分支递增请求序号使在途旧请求失效 | 前端（parent-h5） | ✅ 已完成（2026-12-26，DOC-164：定向 67 + parent-h5 全量 28 文件 282 测试 + tsc/lint/build/coverage 全绿；隔离副本红→绿；`reports/toc-assessment-missing-profile-race-2026-12-26.md`） |
| TOC-UP-030 | parent-h5 隐私控制页删除成功后置删除标记并递增序号忽略迟到/卸载清单响应 | 前端（parent-h5） | ✅ 已完成（2026-12-26，DOC-165：同上；`reports/toc-privacy-overview-late-response-2026-12-26.md`） |
| TOC-UP-031 | 设备解绑/恢复出厂/家庭解绑补齐 @Transactional 多写原子性 | 后端（设备域） | ✅ 已完成（2026-12-26，DOC-166：定向 33 + 后端全量 2639 测试；隔离副本红→绿；`reports/toc-device-write-transactionality-2026-12-26.md`） |
| TOC-UP-032 | ToC 隐私删除事务与解绑 noRollbackFor 修复：unbind 对 BizException 不回滚外层事务，避免跳过失败设备触发 rollback-only | 后端（设备域） | ✅ 已完成（2026-12-27，DOC-167：定向 65 + 后端全量 2643 测试；隔离副本红→绿；`reports/toc-privacy-unbind-rollback-only-2026-12-27.md`） |
| TOC-UP-033 | ToC 验证码校验原子消费：Redis Lua compare-and-delete 防并发重放与误删新验证码 | 后端 | ✅ 已完成（2026-12-27，DOC-168：定向 65 + 后端全量 2643 测试；隔离副本红→绿；`reports/toc-auth-code-atomic-consume-2026-12-27.md`） |
| TOC-UP-034 | ToC 档案更新并发删除零行守卫：更新影响 0 行报不存在且不重建影子身份 | 后端 | ✅ 已完成（2026-12-27，DOC-169：定向 65 + 后端全量 2643 测试；隔离副本红→绿；`reports/toc-profile-update-concurrent-delete-2026-12-27.md`） |
| TOC-UP-035 | parent-h5 toC 档案页删除在途切换编辑其他档案不误清空新编辑态 | 前端（parent-h5） | ✅ 已完成（2026-12-27，DOC-170：定向 74 + parent-h5 全量 28 文件 285 测试 + tsc/lint/build/coverage 全绿；隔离副本红→绿；`reports/toc-profiles-delete-edit-race-2026-12-27.md`） |
| TOC-UP-036 | parent-h5 toC 设备页解绑在途切换其他设备偏好不误关闭新面板 | 前端（parent-h5） | ✅ 已完成（2026-12-27，DOC-171：同上；`reports/toc-devices-unbind-pref-race-2026-12-27.md`） |
| TOC-UP-037 | parent-h5 设备配置页 toC 绑定验证码生成失败可重试重新生成 | 前端（parent-h5） | ✅ 已完成（2026-12-27，DOC-172：同上；`reports/toc-device-bind-code-retry-2026-12-27.md`） |
| TOC-INT-001 | toC 本地 PostgreSQL 集成复核：真实 PG15 + Spring 事务代理验证恢复出厂/档案更新/解绑事务/隐私删除/偏好置空 5 例 | 测试验证 | ✅ 通过（2026-12-27，DOC-173：`TocPostgresIntegrationIT` 5/5、对照回退复现 UnexpectedRollbackException、后端单测 2643；隔离副本已清理；`reports/toc-postgres-integration-2026-12-27.md`；Redis/pgvector/完整 Flyway/CI 仍待补） |
| TOC-UP-038 | `report/online` 信任边界：deviceCode 必须为 SN 的 DeviceCodeUtil 派生值；校验 SN≤32 与已登记 SN 一致；模拟器伪造 SN 400 断言 | 后端（设备域）+ E2E | ✅ 已完成（2026-12-27，DOC-174：`DeviceServiceTest` 31 passed；后端全量 2646；隔离红→绿；生产 UAT PASS=64 含负向检查；`reports/toc-trust-boundary-report-online-2026-12-27.md`） |
| TOC-UP-039 | AI 生成内容显式标识：学生端聊天 header/气泡、家长端成长观察、教师端摘要/档案 | 前端（student/parent/teacher） | ✅ 工程侧已完成（2026-12-27，DOC-175：student 78/978、parent 28/285、teacher 35/221、四端构建部署；固件/导出/元数据待法务与硬件批次；`reports/ai-generated-content-labels-2026-12-27.md`） |
| OPS-REL-001 | 正式发布技术实施：四端路由与安全头、加密启用、数据库换新、后端/前端部署、SSH 加固、UAT 复测 | 生产运维/发布 | ✅ 技术执行完成（2026-12-27，DOC-176：后端/四端 healthy、Flyway 50、加密启用+回填45→清库回填0、UAT PASS=64、SSH 低风险加固；云安全组/WAF 无凭据、异地备份风险接受、法律/密钥离线备份待负责人；`reports/production-release-ops-2026-12-27.md`） |
| COMP-DELIV-001 | 法务与备案交付件：隐私政策/用户协议/儿童规则/法务复核清单草案 + 算法/教育 App/ICP/等保/企业主体清单 | 合规交付 | ✅ 草案交付（2026-12-27，DOC-177：`compliance/README.md` 及 10 份草案/清单；待律师/负责人/机构审定提交；AI 不承担法务角色，红线 #7；`reports/compliance-deliverables-2026-12-27.md`） |
| OPS-BACKUP-001 | 异机加密备份与定期恢复演练：GPG 加密 DB dump+ENCRYPTION_*、Keychain 口令、launchd 每日备份/每月离线恢复演练 | 本机备份/灾备 | ✅ 已实施并首次演练通过（2026-12-27，DOC-178：备份/演练 exit 0、Flyway=50、计数一致；`reports/offsite-encrypted-backup-2026-12-27.md`；口令离线副本与密文离线介质待负责人） |
| TOC-UP-040 | ToC 会话观察合并乐观版本更新：`updateTocObservationFields` 版本条件 + 冲突重读重试 3 次，防并发回写丢失观察 | 后端 | ✅ 已完成（2026-12-27，DOC-179：单测 7 + 全量 2650 + PG 集成 6/6；隔离红→绿；本地提交 `7d1a63e4` 已推送并部署（DOC-186）；`reports/toc-observation-optimistic-merge-2026-12-27.md`） |
| TOC-UP-041 | ToC 设备偏好保存与解绑并发防残留：写入前后家庭归属校验 + 竞态清理偏好 | 后端 | ✅ 已完成（2026-12-27，DOC-180：目标 21 + 全量 2650 + PG 集成 6/6；隔离红→绿；本地提交 `bea8df7a` 已推送并部署（DOC-186）；`reports/toc-preference-save-unbind-race-2026-12-27.md`） |
| TOC-INT-002 | ToC 真实 Redis 集成复核：SETNX 冷却键/失败释放/并发一次短信 + Lua compare-and-delete 并发仅一次登录成功 | 测试验证 | ✅ 通过（2026-12-27，DOC-181：`TocRedisIntegrationIT` 3/3；本地隔离 PG15 + 临时隔离 Redis7 容器+隧道，清理 ABSENT；`reports/toc-redis-integration-2026-12-27.md`；已推送 CI success 并部署生产（DOC-186）） |
| TOC-UP-042 | parent-h5 档案页保存在途切换编辑其他档案不误清空新编辑态；保存当前编辑档案在途时忽略其删除点击 | 前端（parent-h5） | ✅ 已完成（2026-12-27，DOC-182：定向 64 + parent-h5 全量 28 文件 287 测试 + tsc/lint/build/coverage 全绿；隔离红→绿；已推送 CI success 并部署生产（DOC-186）；`reports/toc-profile-save-edit-race-2026-12-27.md`） |
| TOC-UP-043 | toC 认证限流原子 INCR+EXPIRE Lua 脚本，防计数键无 TTL 永久锁号 | 后端 | ✅ 已完成（2026-12-27，DOC-183：单测 19 + 后端全量 2651 + Redis 集成 4/4 + PG 集成 6/6；隔离红→绿；已推送 CI success 并部署生产（DOC-186）；`reports/toc-auth-rate-limit-atomic-2026-12-27.md`） |
| TOC-UP-044 | 启用字段加密后 toC 手机号等值检索修复：`FieldEncryptionService.encryptDeterministic`（`v{n}d:` 确定性 IV）+ 仅手机号字段确定性标记 + 回填归一化历史随机/明文密文 + `TocAuthService` 注册/登录改用确定性密文 | 后端（安全/认证） | ✅ 已完成（2026-12-27，DOC-184：单测定向 50 + 后端全量 2661 + 真实 PG 集成 7/7 + Redis 集成 4/4；隔离红→绿；无 schema/API 变更；已推送 CI success 并部署生产（DOC-186）；`reports/toc-phone-encryption-searchable-2026-12-27.md`；部署前生产登录受影响） |
| TOC-UP-045 | parent-h5 toC 登录页发送验证码在途修改手机号/卸载后迟到响应不污染回显、倒计时与错误提示；手机号变更清空旧回显与倒计时 | 前端（parent-h5） | ✅ 已完成（2026-12-27，DOC-185：红 3 failed→定向 78 + parent-h5 全量 28 文件 290 测试 + tsc/lint/build/coverage 全绿；隔离红→绿；已推送 CI success 并部署生产（DOC-186）；`reports/toc-login-stale-code-response-2026-12-27.md`） |
| OPS-REL-002 | 推送 TOC-UP-040~045 并部署生产：CI success + 生产 backend/parent-h5 部署 + 启用加密下 toC 注册→登录→重复注册被拒定向验证 | 运维/发布 | ✅ 已完成（2026-12-27，DOC-186：CI run 52093967270 success；生产镜像 `sha256:386b0e22` healthy、加密启用 activeKeyVersion=1、回填 total=0；parent-h5 24 文件 md5 一致；toC 定向验证 PASS 并清理合成账号（计数 0）；`reports/production-deploy-toc-fixes-2026-12-27.md`） |
| COMP-INT-001 | 数据保留期清理与同意撤回真实 PostgreSQL 集成验证：`DataRetentionCleanupIT` 2 例（180/365 清理规则、撤回学生优先清理、系统级审计异步落库、同意撤回全流程+幂等） | 测试验证（合规） | ✅ 已通过（2026-12-27，DOC-187：隔离 PG15 2/2 + 负向对照红 + 同库 Toc PG IT 9/9；后端全量 2661 tests 0 failures/0 errors/0 skipped；无生产代码/schema/API 变更；已推送 CI success（run 52099913240，PG16 全 50 迁移下 2/2、failsafe IT 43/43）；`reports/data-retention-cleanup-pg-it-2026-12-27.md`） |
| TOC-UP-046 | parent-h5 同意管理页撤回在途防重入：`withdrawingRef` 同步锁、撤回中禁用取消与忽略切换孩子 | 前端（parent-h5） | ✅ 已完成（2026-12-27，DOC-188：红 2 failed→定向 37 + parent-h5 28 文件 293 测试 + tsc/lint/build/coverage 全绿；隔离红→绿；本地提交未推送；`reports/parent-h5-consent-verify-submit-race-2026-12-27.md`） |
| TOC-UP-047 | parent-h5 登录/注册页提交在途防重：`submittingRef` 同步锁（覆盖 onClick 与 form submit 双路径及快速双击） | 前端（parent-h5） | ✅ 已完成（2026-12-27，DOC-188：红 2 failed→定向 37 + parent-h5 28 文件 293 测试 + tsc/lint/build/coverage 全绿；隔离红→绿；本地提交未推送；`reports/parent-h5-consent-verify-submit-race-2026-12-27.md`） |
| TOC-048 | 校园家长端家庭码注册账号接管漏洞修复（已注册手机号追加绑定必须校验原密码）+ 并发注册/追加绑定唯一约束转业务错误 + `ParentAuthFlowIT` 真实 PG 集成测试 | 后端（认证安全） | ✅ 已完成（2026-12-27，DOC-189：单测红 3 failures→13/13 + 后端全量 2664 tests + ParentAuthFlowIT 1/1（负向对照红）+ 三 IT 同库 10/10；无 schema/API 变更；本地提交未推送；`reports/parent-register-password-takeover-2026-12-27.md`） |
| OPS-REL-003 | 推送并部署家长注册账号接管修复（TOC-048）与 parent-h5 提交防重（TOC-UP-046/047）：CI success + 生产 backend/parent-h5 部署 + 生产定向验证（错密码拒绝/原密码追加绑定） | 运维/发布 | ✅ 已完成（2026-12-27，DOC-190：CI run 52102904477 success；生产 backend `sha256:6850101e` healthy、加密启用回填 total=0；parent-h5 24 文件 md5 一致；生产定向验证 PASS 并清理临时数据（基线 `0|0|4`）；`reports/production-deploy-parent-auth-2026-12-27.md`） |
| TOC-049 | toB 手机验证码并发原子性加固：`sendCode` setIfAbsent 原子冷却抢占+失败释放；`verifyCode` Lua compare-and-delete 原子消费 + `PhoneVerificationRedisIT` 真实 Redis 集成测试 | 后端（认证/短信安全） | ✅ 已完成（2026-12-27，DOC-191：单测红 3 failures+2 errors→9/9 + 后端全量 2669 tests + 真实 Redis IT 3/3 + GuardianConsentFlowIT 6/6 同批 9/9；无 schema/API 变更；隔离资源已清理；本地提交未推送；`reports/phone-verification-redis-atomic-2026-12-27.md`） |
| OPS-REL-004 | 推送并部署手机验证码 Redis 原子性加固（TOC-049）：CI success + 生产 backend 重建 + 生产并发定向验证（setIfAbsent 原子冷却 [200,400]） | 运维/发布 | ✅ 已完成（2026-12-27，DOC-192：CI run 52105393512 success；生产 backend `sha256:1ea759d0` healthy、加密启用回填 total=0；生产定向验证 PASS 并清理恢复基线 `users=4/consent_records=0/audit_logs=1/used_count=0`；`reports/production-deploy-sms-atomic-2026-12-27.md`） |
| OPS-REL-005 | 推送并部署后端 Redis 原子性收口（TOC-050）：CI success + 生产 backend 重建 + 生产定向验证（ToC 即时废码/单次消费 + toB 并发冷却/8 线程并发错误不绕过） | 运维/发布 | ✅ 已完成（2026-12-28，DOC-194：CI run 52237334322 success、failsafe IT 54、覆盖率 91%/90%；生产 backend `sha256:dde88875` healthy、加密启用回填 total=0；生产定向验证 PASS 并清理恢复基线 `users=4/consent_records=0/audit_logs=2/toc_family_accounts=0/used_count=0`；`reports/production-deploy-redis-atomic-2026-12-28.md`） |
| TOC-050 | 后端 Redis 原子性收口：toB/toC 验证码单脚本原子校验/写入即时废码；RateLimiter/UsageTimeLimit/LoginLockout 原子计数+TTL；RedisChatMemoryRepository 原子写+TTL；新增 RedisAtomicityIT 7 例 | 后端（安全/可用性/隐私） | ✅ 已完成（2026-12-28，DOC-193：单测红 24F+4E→定向 75/75 + 后端全量 2675 tests 0 failures/0 errors/0 skipped；真实 Redis IT 7/7 + 同批 20/20；负向对照旧实现 2/2 红；隔离资源已清理；本地提交未推送；`reports/redis-atomicity-hardening-2026-12-28.md`） |
| TOC-051 | Refresh Token 轮换并发重放修复：`TokenBlacklistService.consumeIfActive` Redis SET NX PX 原子消费旧 jti，`AuthController.refresh` 用原子消费替代检查+签发+拉黑两步；新增真实 Redis 并发用例 | 后端（认证安全） | ✅ 已完成（2026-12-28，DOC-195：红 AuthControllerTest 1F（expected 1 but was 2）→ 定向 8/8 + 34/34 + 后端全量 2680 tests 0 failures/0 errors/0 skipped；真实 Redis IT 8/8 + 同批 21/21；无 schema/API 变更；隔离资源已清理；本地提交未推送；`reports/refresh-token-rotation-race-2026-12-28.md`） |
| OPS-REL-006 | 推送并部署 Refresh Token 轮换原子消费（TOC-051）：CI success + 生产 backend 重建 + 生产定向验证（8 线程并发 refresh 同一 token 仅 1 成功、7 拒绝 401 code=20001；重放 401；新 token 单次轮换 200/再重放 401） | 运维/发布 | ✅ 已完成（2026-12-29，DOC-196：CI run 52419821613 success、failsafe IT 55、覆盖率 91%/90%；生产 backend `sha256:a1cb95aa` healthy、加密启用回填 total=0；生产定向验证 PASS 并清理恢复基线 `toc_family_accounts=0/users=4/consent_records=0/audit_logs=2/DEMO2026 used_count=0`；`reports/production-deploy-refresh-atomic-2026-12-29.md`） |
| TOC-052 | 试用邀请码并发消费原子性修复：`TrialInviteCodeMapper.consumeOne` 条件 UPDATE 原子消费（单次码同 SQL 绑定/used_count 自增/未用尽未过期未绑定校验）；`TrialAuthService` 消费失败 20005 不建用户；新增 `TrialInviteCodeAtomicityIT` | 后端（认证/准入安全） | ✅ 已完成（2026-12-29，DOC-197：红 IT 2 failures（单次码 1 vs 5、共享码 3 vs 12）→ 绿 2/2 + TrialAuthServiceTest 17/17 + 后端全量 2681 tests 0 failures/0 errors/0 skipped；真实 PG15 + Redis 7 同批 29/29；无 schema/API 变更；隔离资源已清理；本地提交未推送；`reports/trial-invite-code-atomicity-2026-12-29.md`） |
| OPS-REL-007 | 推送并部署试用邀请码原子消费（TOC-052）：CI success + 生产 backend 重建 + 生产定向验证（单次码 8 并发仅 1 成功且 bound/used_count=1、重放 400；共享码 max_uses=3 12 并发恰好 3 成功且 used_count=3、重放 400 code=20005） | 运维/发布 | ✅ 已完成（2026-12-29，DOC-198：CI run 52443956646 success、failsafe IT 57、覆盖率 91%/90%、PG16 Flyway 50；生产 backend `sha256:7f77684b` healthy、加密启用回填 total=0；生产定向验证 PASS 并清理恢复基线 `users=4/consent_records=0/audit_logs=3/trial_invite_codes=4/DEMO2026=100:0:active`；`reports/production-deploy-invite-atomic-2026-12-29.md`） |
| TOC-053 | 设备绑定验证码失败计数回滚与并发绑定竞态修复：`DeviceService.bind` `@Transactional(noRollbackFor = BizException.class)` 使 fail_count/locked_until 落库；`requireDeviceForUpdate` 设备行锁串行化 bind/unbind/factoryReset；新增 `DeviceBindAtomicityIT` 2 例 | 后端（设备绑定安全） | ✅ 已完成（2026-12-29，DOC-199：红 IT 2 failures（fail_count 1 vs 0、并发成功 1 vs 2）→ 绿 2/2 + DeviceServiceTest 33/33、后端全量 2683 tests 0 failures/0 errors/0 skipped；真实 PG15 + Redis 7 批 31/31；隔离资源已清理；本地提交未推送；`reports/device-bind-atomicity-2026-12-29.md`） |
| OPS-REL-008 | 推送并部署设备绑定失败计数与并发绑定原子化（TOC-053）：CI success + 生产 backend 重建 + 生产定向验证（3 次错误码 fail_count=3/locked_until 非空、锁定期内正确码被拒；双未使用验证码 3 轮并发绑定每轮 1 成功/1 拒绝、ACTIVE=1/used=1） | 运维/发布 | ✅ 已完成（2026-12-29，DOC-200：CI run 52469404200 success、failsafe IT 59、覆盖率 91%/90%、PG16 Flyway 50；生产 backend `sha256:57326ae4` healthy、加密启用回填 total=0；生产定向验证 PASS 并清理恢复基线 `toc_family_accounts=0/device=0/device_bindings=0/device_bind_codes=0/users=4/consent_records=0/audit_logs=3/trial_invite_codes=4/DEMO2026=100:0:active`；回滚素材保留；`reports/production-deploy-device-bind-2026-12-29.md`） |
| TOC-054 | 设备在线状态回写与绑定态变更并发原子性修复：`reportOnline`/`createBindCode` `@Transactional` + 设备行锁（`findDeviceForUpdate`/`requireDeviceForUpdate`）；首次注册 `DeviceMapper.insertIfAbsent`（`ON CONFLICT DO NOTHING` 冲突后锁定重读按 token 规则校验）；`bound = isBound(device)` 且状态回写与凭证签发同事务；新增 `DeviceStateAtomicityIT` 5 例 | 后端（设备状态机安全） | ✅ 已完成（2026-12-29，DOC-201：红 IT 5 failures（`ONLINE_BOUND` vs `ONLINE_UNBOUND`、`ONLINE_UNBOUND` vs `ONLINE_BOUND` ×2、`DuplicateKeyException` vs `BizException`、createBindCode 返回 Map 而非 BizException）→ 绿 5/5 + DeviceServiceTest 36/36、后端全量 2686 tests 0 failures/0 errors/0 skipped；真实 PG15 同批 19/19；无 schema/API 变更；隔离资源已清理；本地提交未推送；`reports/device-online-state-atomicity-2026-12-29.md`） |
| OPS-REL-009 | 推送并部署设备在线状态回写与绑定码并发原子化（TOC-054）：CI success + 生产 backend 重建 + 生产定向验证（5 设备×6 并发首次上线每台 1×200+5×401 单行 ONLINE_UNBOUND；已绑定 bind-code 400 设备已绑定；Race A unbind+6 并发 5 轮终态 ONLINE_UNBOUND/ACTIVE=0、Race B bind+5 并发 5 轮终态 ONLINE_BOUND/ACTIVE=1） | 运维/发布 | ✅ 已完成（2026-12-29，DOC-202：CI run 52490619302 success、failsafe IT 64、覆盖率 91%/90%、PG16 Flyway 50 迁移；生产 backend `sha256:33f947ee` healthy、加密启用回填 total=0；生产定向验证 PASS 并清理恢复基线 `toc_family_accounts=0/users=4/consent_records=0/audit_logs=3/trial_invite_codes=4/device=0`；巡检 ERROR=2 含既有 UsageCollector 定时任务 Instant 绑定失败，另立 TOC-055；回滚素材保留；`reports/production-deploy-device-state-2026-12-29.md`） |
| TOC-055 | 计量采集定时任务时间参数绑定修复：`UsageCollector.collectLlmCalls`/`collectActiveStudents` 时间参数 `Instant` → `OffsetDateTime`（UTC）；`UsageCollectorTest` 断言参数类型；新增 `UsageCollectorPostgresIT` 2 例 | 后端（计量采集） | ✅ 已完成（2026-12-29，DOC-203：红 单测 2 failures（实际为 `java.time.Instant`）+ IT 2 errors（`PSQLException: Can't infer the SQL type to use for an instance of java.time.Instant`）→ 绿 单测 2/2 + IT 2/2；后端全量 2686 tests 0 failures/0 errors/0 skipped；真实 PG15 同批 21/21；无 schema/API 变更；隔离资源已清理；本地提交未推送；活跃学生快照口径差异待决策；`reports/usage-collector-instant-binding-2026-12-29.md`） |
| OPS-REL-010 | 推送并部署计量采集定时任务时间参数绑定修复（TOC-055）：CI success + 生产 backend 重建 + 生产定时任务验证（部署后首个 30 分钟边界 10:00:00Z 无 UsageCollector/调度异常日志，ERROR=1 仅 SMS-DEV-ONLY） | 运维/发布 | ✅ 已完成（2026-12-31，DOC-204：CI run 52939489401 success、UsageCollectorPostgresIT 2/2、failsafe IT 66、覆盖率 91%/90%、PG16.16 Flyway 50 迁移；生产 backend `sha256:d7baee75` healthy、加密启用回填 total=0；`2026-12-31T10:00:00Z` 定时任务成功执行（旧实现每 30min 失败、48h 98 条）；DB 只读复核 `usage_events=0/model_call_logs=0` 基线一致；回滚素材保留；`reports/production-deploy-usage-collector-2026-12-31.md`） |
| TOC-COV-001 | parent-h5 覆盖率门禁本地验证（CI 同款 `vitest run --coverage` ≥80% 四维度） | 测试验证 | ✅ 通过（2026-12-26，DOC-158：Statements 91.39% / Branches 84.87% / Functions 86.93% / Lines 93.98%；隔离副本清理 ABSENT；`reports/toc-parent-h5-coverage-verification-2026-12-26.md`） |
| OPS-PROD-001 | 生产环境技术复建/密钥核查/备份卷+cron+恢复演练/安全加固/真实环境 UAT 复测 | 运维/部署/验证 | ✅ 技术执行完成（2026-12-26，DOC-159：远程 mindsafe 最新代码 healthy、backup 704K+隔离 restore 通过、cron 安装、权限/外部安全核查、smoke 32/32、sim PASS=64 FAIL=0；root/云/正式审批/数据清洁/异地备份仍阻塞；`reports/production-rebuild-ops-2026-12-26.md`） |
