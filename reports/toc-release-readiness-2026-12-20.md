# toC 家庭版服务端发布就绪加固与多场景验证报告（2026-12-20）

> 对应设计：`design/doing/102_toC儿童陪伴聊天助手_升级方案与SPEC.md`（§四quinquies，TOC-UP-007）、`design/doing/100_终端对话版本_ESP32-S3硬件接入方案与SPEC.md`（§4.5 发布就绪加固补充）
> 环境：远程 UAT 独立项目 `mindsafe`（`https://yun.gxjugu.com`，`/guju/mindsafe`）
> 范围：**服务端**（backend Java + voice-service 验证 + 设备模拟器）；parent-h5 与固件本轮未改
> 安全声明：本报告不含任何密钥/token/密码/完整测试手机号；所有测试账号为随机合成手机号，验证后通过隐私删除 API/专项清理清理；UAT 遗留合成测试数据已清理。

---

## 一、结论

1. 已按负责人「先 push，再深度分析 2C 整体方案与当前实现、全面测试、迭代完善服务端、多场景模拟验证、具备正式发布测试条件并为硬件终端联调做准备」指令完成本轮工作。
2. Phase B 本地 7 个提交已推送 `origin/main`（`bc0f5878..ba9a0e5b`）；本轮新增加固提交见文末（本地提交，待负责人确认推送）。
3. 深度审计 + 实测发现并修复 **12 类真实问题**（含 4 类隐私/凭证越权类 P0/P1 实测复现问题、1 类儿童评估误报问题、1 类跨家庭偏好泄漏问题、1 类输出安全误通知问题等），全部在当前轮次闭环。
4. 本地后端全量单测 **2631 tests，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**。
5. 远程 UAT 重新部署（backend healthy；`voice-service` 已启动 healthy 并加载 DashScope ASR + emotion2vec+ SER），增强版设备模拟器 **PASS=64 FAIL=0**（含真实 DeepSeek 对话、`voice/analyze` 真实 ASR、TTS、多孩选择、风险分级、隐私删除/令牌失效/偏好清理等）。
6. 距「正式商用发布」仍有两项需负责人/法务决策的门禁（阿里云短信与合规口径、加密开启）；CI 两项既有失败已于 2026-12-20 授权修复（DOC-135，见 `reports/ci-remediation-2026-12-20.md`）；硬件终端编程仍按 doing/101 暂缓并提醒后续启动。

---

## 二、2C 整体方案与当前实现盘点（审计基线）

| 能力域 | 当前实现（审计确认） | 本轮结论/改动 |
|--------|----------------------|---------------|
| 家庭账号/认证 | 手机号验证码注册/登录、access+refresh 双 token、Redis 验证码 5min + 60s 冷却、限流 | 加密/限流基础可用；修复禁用账号 refresh 绕过、手机号格式校验、验证码 5 次失败锁定、并发重复注册 500 |
| 孩子档案 | 一账号多孩 CRUD、影子用户（user_id=profileId, tenant=TOC）+ 监护人同意（`guardian_consent`/`toc-v1.0`） | 修复无边界校验导致 DB 500/静默清空；删除联动 `TocDataEraser` 完整 |
| 设备链路 | `report/online`（自动注册+token/secret）、heartbeat/status、`config/pull`（children/preferences/defaultProfileId）、`dialogue/session`（2h 孩子 token）、`report/renew`（HMAC 轮换） | 修复偏好跨家庭/隐私删除残留、`config/pull` 匿名边界、签名 nonce 重放；多孩选择契约实测通过 |
| 对话引擎 | 复用 toB `ConversationServiceImpl` + `TOC_001` 提示词、L0~L4 支持等级与 `mode`、风险融合/RED 硬短路、安全模式、每日 30 分钟限制 | 修复 TOC 消息情绪标签复制导致 L2 误报；修复输出安全事件误通知教师/污染评估；toB 零回归 |
| 会话后观察/评估 | `AUX_TOC_001` 清洗落库（`toc_observations` ≤20，无原文）、`trends`（4 周桶/月报/周对比）、完整周报 `/assessment/weekly` | 同等级周对比按负面占比/风险变化判定方向；过滤输出安全系统事件 |
| 家长预警 | `TocGuardianAlertService` ORANGE/RED、泛化文案、`SmsService.sendGuardianAlert`（logging/aliyun 专用模板）、Redis 去重 | 去重升级为真正滚动 1h，失败释放去重键可重试 |
| 隐私擦除 | `TocDataEraser` 清 DB 多表 + `TocPrivacyService` 解绑/删档案/禁用账号 + 审计 | 补清 Redis 对话缓存/会话状态/usage/预警键与 `device_preferences`；凭证即时失效 |
| 家长端 H5 | toC 登录/档案/设备/偏好/隐私/成长观察页（2026-12-20/21 TOC-UP-008/010/011/012/013/014 后 260 测试；2026-12-26 TOC-UP-015 后 261 测试、TOC-UP-016 后 264 测试、TOC-UP-017 后 266 测试、TOC-UP-018/019/020 后 269 测试、TOC-UP-022 后 274 测试、TOC-UP-023/024 后 280 测试、TOC-UP-029/030 后 282 测试） | 本轮服务端范围未改；**后续 TOC-UP-008（DOC-136）已补齐 trends/周报/兴趣演变展示（`reports/toc-parent-trends-weekly-2026-12-20.md`）** |
| 语音/TTS | `/api/v1/voice/analyze`（multipart≤10MB，内存处理）、`/api/v1/tts/synthesize`（≤500 字） | `voice-service` 启动并实测真实 ASR/SER 返回；TTS 音频 200 |
| 运维/CI | Docker Compose 独立项目、片段式 nginx、Prometheus/Actuator | 远程部署 healthy；CI 两项既有失败已修复（DOC-135：ubuntu-24.04 固定 + torch 2.10.0+cpu） |

---

## 三、发现的问题、实测证据与修复

| # | 严重度 | 问题（实测/审计证据） | 根因 | 修复 | 复测 |
|---|--------|------------------------|------|------|------|
| 1 | **P0 隐私/越权** | 隐私删除后账号 DISABLED，旧 `refreshToken` 仍能换新 accessToken，且可用新 token 继续创建孩子档案（UAT 实测 HTTP 200） | `/auth/refresh` 未校验 `toc_parent` 账号状态；大部分 `/toc/**` 服务不检查账号状态 | 新增 `TocAccountGuard`；`AuthController.refresh` 对 `toc_parent` 校验 ACTIVE；`JwtAuthenticationFilter` 对 `toc_parent` 校验账号状态并仅允许 `/api/v1/toc/**`、`/api/v1/auth/**` | 模拟器 `[10]`：旧 refresh 401、旧家长 access 401；单测 `AuthControllerTest`/`JwtAuthenticationFilterTest`/`TocAccountGuardTest` 全绿 |
| 2 | **P0 隐私/越权** | 隐私删除/档案删除后，已签发孩子 accessToken（2h）仍被认证：访问日记返回 500（FK 冲突）、旧会话消息尝试进入业务层（实测） | JWT 过滤器只验签不验影子用户存续；`TocObservationService` 仅防画像复活 | 过滤器对 TOC 租户 student token 校验影子用户存在/ACTIVE/userType=student（`TocAccountGuard.isActiveChildUser`）；失效后 401 | 模拟器 `[10]`：旧孩子 token 调聊天接口 401；单测覆盖 |
| 3 | **P0 隐私** | 隐私删除只清 DB：Redis `chat:memory:{TOC}:{sid}` 仍保存学生消息原文（TTL 2h），`session:state` 保留会话状态/个人信息，usage/预警键残留（UAT `redis-cli` 实证） | `TocDataEraser` 未清理 Redis | `TocDataEraser` 注入 `StringRedisTemplate`：按 sessionId 清理 chat memory/session state（含旧格式）/nudge，按 profile 清理当日+前日 usage/warned 与预警去重键；Redis 异常仅告警不阻断 DB 擦除 | 专项实测：开放会话→隐私删除后该 session/profile 的 Redis 内容键 0（仅 1min 瞬态 `ratelimit` 键自然过期）；单测 `TocDataEraserTest` 覆盖 |
| 4 | **P0 隐私/跨家庭泄漏** | 隐私删除/解绑后 `device_preferences` 残留；匿名 `config/pull` 返回旧偏好（volume=77/voicePersona=bobo），设备改绑新家庭后新家庭也拉到旧家庭偏好（UAT 实测） | `preferencesForPull` 仅按 `deviceCode` 全局首行；`pullConfig` 未限定 ACTIVE FAMILY 绑定；解绑/删除未清理偏好 | `preferencesForPull(deviceCode, familyAccountId)` 双条件；`pullConfig` 仅 `ONLINE_BOUND + ACTIVE FAMILY` 时下发 children/preferences；`TocDeviceService.unbind` 与 `TocPrivacyService.deleteAllData` 清理偏好（含解绑失败兜底） | 模拟器 `[10]`：删除后 `config/pull` 无 preferences；单测 `DevicePreferenceServiceTest`/`DeviceServiceTest`/`TocPrivacyServiceTest`/`TocDeviceServiceTest` 覆盖 |
| 5 | **P1 儿童评估/通知污染** | TOC 会话输出安全违规（`output_filter`/`output_review`）仍 `riskEventWriter.write(event, true)` 走学校教师通知；且该 `risk_events` 被成长观察计入 RED/ORANGE → 孩子因系统输出问题被误判 L3/L4 | `ConversationRiskProcessor` Phase B 已按租户区分，但 `OutputSafetyReporterImpl` 与评估聚合未同步 | `OutputSafetyReporterImpl` 对 TOC `needsNotify=false`（仅内部留痕）；`TocAssessmentService` 聚合排除 `detected_by in (output_filter, output_review)` 事件 | 单测：`OutputSafetyReporterImplTest` TOC 用例、`TocAssessmentServiceTest#ignoresOutputSafetyEvents` 通过 |
| 6 | **P1 评估误报** | TOC 每条学生消息摘要复制会话入场情绪；设备端按保守策略把 neutral/unknown 映射为 `nervous`（负面），导致正常聊天满 5 条即可能触发 L2「负面占比≥60%」误报 | `ConversationServiceImpl` 统一传 `session.getEmotionTag()`；与设备端保守映射叠加 | 新增 `ConversationServiceImpl.resolveSummaryEmotionLabel`：TOC 仅采用本轮有效语音情绪（置信度>0.6），否则 `neutral`；toB 保持原语义 | 单测 `ConversationServiceImplTest#tocSummaryEmotionLabelUsesPerTurnSignal` 通过；设计文档同步 |
| 7 | **P1 安全预警可靠性** | 家长预警去重键拼接 `yyyyMMddHH`：整点边界 1 分钟内可重复；短信发送失败仍占键 1h，后续同等级预警被静默跳过 | 去重键设计按小时号 + 发送失败未回滚 | 去重键改为 `toc:guardian-alert:{profileId}:{severity}` 滚动 1h；失败/异常/档案缺失释放键 | 单测 `TocGuardianAlertServiceTest` 7 用例（含失败释放/异常释放/缺档案释放）通过；模拟器 RED 场景日志确认 `level=紧急关注` |
| 8 | **P1 设备签名** | `report/renew`/签名通道校验未消费 nonce，±5min 窗口内同一签名请求可重放（renew 虽轮换 secret，但 report LOG/ENFORCE 场景存在重放窗口） | `verifyRequestSignature` 只用时间戳窗口 | `DeviceSecurityService` 增加 Redis `device:nonce:{deviceCode}:{nonce}` 10min 一次性消费（Redis 异常 fail-open + WARN）；保留 2 参测试构造器 | 单测 `DeviceSecurityServiceTest` 20 用例（含重放拒绝/Redis 异常 fail-open）通过；模拟器 `[9]` 续期错误签名/重放均 401 |
| 9 | **P1 稳定性/契约** | 档案/偏好入参无校验（超长昵称等触发 DB 500、更新非法年龄静默清空）；`TocDeviceController.bind` 裸 Map 解析；SSE 端点错误 Accept 导致 406 未被全局处理落 500；空请求体 NPE | 缺少输入边界与异常映射 | `TocFamilyService`：昵称非空且≤50、年龄 1-18、性别枚举、兴趣≤500、更新类型错误 400；`DevicePreferenceService`：音色≤32/对话偏好≤64；`TocDeviceController` 类型化 `BindRequest`；TOC 控制器空请求体 400；`GlobalExceptionHandler` 新增 406 映射 | 模拟器 `[1][2][4]` 非法验证码/超长昵称/越界年龄/非法性别/超长音色均 400 且提示清晰；单测 `TocFamilyServiceTest`/`TocDeviceControllerTest`/`GlobalExceptionHandlerTest` 通过 |
| 10 | **P2 认证加固** | `login/register` 未校验手机号格式；验证码可尝试次数无上限；并发重复注册唯一约束异常落 500 | 认证校验缺口 | `TocAuthService` 统一 `validatePhone`；验证码失败计数 `toccode:{phone}:attempts` ≥5 锁定并清除；`register` 捕获 `DuplicateKeyException` 转 400 | 单测 `TocAuthServiceTest` 16 用例（新增 3 项）通过；模拟器错误验证码注册 400 |
| 11 | **P2 评估语义** | 同等级周对比只比较等级差，负面占比/风险事件明显变化仍显示 stable；社交维度风险类型大小写敏感 | 规则实现简化 | `TocAssessmentService` 同等级按风险事件/负面占比（±0.10）判 worsening/improving；风险类别转小写匹配 | 单测 `TocAssessmentServiceTest` 13 用例（新增同档位反向用例）通过 |
| 12 | **P2 设备配置边界** | 若存在残留 ACTIVE FAMILY 绑定但设备状态非 `ONLINE_BOUND`，`config/pull` 仍可能匿名下发 children | 仅按绑定状态判断 | `pullConfig` 要求 `ONLINE_BOUND + ACTIVE FAMILY` 双条件 | 单测 `DeviceServiceTest#pullConfigUnboundHasNoPreferences` 及定向测试通过 |

---

## 四、验证与证据

### 4.1 本地自动化回归

- 命令：`mvn -f backend/pom.xml test`（JAVA_HOME=JDK21，本机未启动测试环境/数据库）
- 结果：**BUILD SUCCESS，2631 tests，0 failures / 0 errors / 0 skipped**
  - 模块：common 46 / domain 72 / ai 530 / service 1368 / api 603 / app 12
  - 新增：`TocAccountGuardTest`（2）、`TocFamilyServiceTest`（+2）、`TocAuthServiceTest`（+3）、`TocDataEraserTest`（+2）、`TocGuardianAlertServiceTest`（+2）、`TocPrivacyServiceTest`（+1）、`TocAssessmentServiceTest`（+2）、`JwtAuthenticationFilterTest`（+5）、`AuthControllerTest`（+2）、`GlobalExceptionHandlerTest`（+1）、`OutputSafetyReporterImplTest`（+2）、`DeviceSecurityServiceTest`（+2）、`DevicePreferenceServiceTest`（+3）、`DeviceServiceTest`（+1）、`ConversationServiceImplTest`（+1）等。
- `tests/e2e/toc-device-sim.py` `python3 -m py_compile` 通过。
- parent-h5 未改动，保持 233 测试 + `tsc --noEmit` + 生产构建全绿基线。

### 4.2 远程 UAT 部署与验证

- 部署：rsync 最新 backend → 远程 `docker compose -p mindsafe ... build backend && up -d backend`（`build-backend-final.rc=0`），`mindsafe-backend` healthy（`/actuator/health` 200）；无 DB schema 变更（V1→V50 不变）。
- `voice-service`：远程镜像已就绪并启动 `mindsafe-voice`（healthy；ASR=dashscope + SER=emotion2vec+ 模型加载完成）；实测 `/api/v1/voice/analyze`（16k mono WAV，合成中文语音）200，voice-service 日志 `text_len=13, emotion=neutral(1.00), duration=3.1s`，backend 日志 `语音分析完成: text_len=13`。
- `tests/e2e/toc-device-sim.py --base-url https://yun.gxjugu.com --wav <16k_mono.wav>`：**PASS=64 FAIL=0**，覆盖：
  - 原有：注册/refresh、档案、设备上线/绑定/偏好、单孩自动会话、跨家庭隔离、SSE 真实 DeepSeek 回复、TTS 音频（200/204）、session close、成长观察 L0~L4/趋势/周报、mode=knowledge 与非法回落、RED 硬短路/家长泛化预警/周报风险、HMAC renew。
  - 本轮新增：错误验证码注册 400；超长昵称/越界年龄/非法性别/超长音色偏好 400；多孩 config/pull（2 孩）与未传 profileId 要求选择、指定第二档案建会话；孩子 token 访问家长端点 403；家长 token 访问学生对话端点 401；续期错误签名 401；续期重放 401；隐私删除后旧家长 access 401、旧 refresh 401、旧孩子 access 401、设备会话拒绝、config/pull 无 children 且无残留 preferences；`[7]` 真实 WAV 上传返回 text/emotion。
- 专项实测：
  - 开放会话发送消息（不关闭）→ 隐私删除 → 远程 Redis 扫描该 sessionId/profileId：`chat:memory`/`session:state`/`usage:time`/`toc:guardian-alert` 残留 0（仅 1min 内 `ratelimit` 瞬态键）；DB users/student_profiles/sessions/risk/toc_child_profiles/device_preferences 计数 0。
  - 修复后的隐私删除 API 清理 12 个历史遗留 ACTIVE 合成测试账号（全部 `ok`），TOC 租户业务表与 ACTIVE 账号计数清零；清理历史上旧代码残留的 10 条 disabled 账号 device_preferences；清理专项探测设备记录。
  - 后端日志无未预期 500；预期业务 4xx/401 日志清晰；RED 场景日志 `[SMS-DEV-ONLY] ... level=紧急关注`（logging 通道，按设计仅日志）。

### 4.3 已登记项（CI 两项已于 2026-12-20 授权修复；其余需负责人决策/授权）

| 项 | 现状/证据 | 建议/红线 |
|----|-----------|-----------|
| CI 既有失败 1：`Backend Build & Test` Schema Snapshot Gate | ✅ 2026-12-20 已修复（DOC-135）：runner `ubuntu-latest` 实测为 ubuntu-26.04 无 `postgresql-client-16`；`backend-build-test` 固定 `runs-on: ubuntu-24.04` 并输出 `pg_dump --version` | 修改 `.github/workflows/ci.yml` 已获负责人授权（红线 #2）；CI run 50627655671 Backend Build & Test success |
| CI 既有失败 2：Dependency Vulnerability Scan | ✅ 2026-12-20 已修复（DOC-135）：`voice-service` torch/torchaudio `2.6.0`→`2.10.0`（+cpu）消除 CVE-2026-24747，同步 Dockerfile/requirements/prepare-funasr.sh；推送后 frontend Trivy 新暴露 source-map-js/adm-zip/sharp 高危亦通过 overrides+lock 升级修复；本地 voice pytest 56 passed/1 skipped、student-h5 975 tests、parent-h5 233 tests + 双端 build 通过 | 详见 `reports/ci-remediation-2026-12-20.md`；CI run 50627655671 Dependency Vulnerability Scan success（backend+frontend） |
| 真实短信 | 远程 `SMS_PROVIDER=logging`，`MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE` 为空；真实预警短信未发送（日志回显） | 需负责人提供阿里云凭证/签名/专用模板（变量 `level`）+ 法务复核文案（红线 #7）；启用后设 `MINDSAFE_SMS_LOGGING_ECHO_CODE=false` |
| 字段加密 | 远程 `ENCRYPTION_ENABLED=false`（配置了密钥但未启用），数据明文落库 | 正式商用前按 COMP-008/合规评估决定是否开启加密与迁移方案（涉及配置/数据迁移，红线 #2/#3） |
| parent-h5 展示 | ✅ 2026-12-20 TOC-UP-008（DOC-136）已补齐趋势/周报/兴趣演变展示（`reports/toc-parent-trends-weekly-2026-12-20.md`；parent-h5 28 文件 236 测试 + tsc + build 通过）；TOC-UP-010（DOC-138）修复设备偏好面板加载/保存竞态（`reports/toc-preference-panel-fix-2026-12-20.md`）；TOC-UP-011（DOC-139）修复隐私控制页删除后跳转与失败处理（`reports/toc-privacy-post-delete-navigation-2026-12-20.md`；28 文件 250 测试 + tsc + build 通过）；TOC-UP-012（DOC-140）修复校园家长端情绪周报页多孩子切换迟到响应/失败残留旧周报与无绑定孩子空态不显示（`reports/toc-report-child-switch-race-2026-12-21.md`；28 文件 254 测试 + tsc + build 通过）；TOC-UP-013（DOC-141）修复校园家长端同意管理页切换孩子授权状态迟到覆盖/提前结束加载与二次确认状态跨孩子残留（`reports/toc-consent-child-switch-state-2026-12-21.md`；28 文件 257 测试 + tsc + build 通过）；TOC-UP-014（DOC-142）修复 toC 登录页验证码/登录注册并发提交（在途锁、按钮禁用、倒计时定时器清理；`reports/toc-login-concurrent-submit-2026-12-21.md`；28 文件 260 测试 + tsc + build 通过）；TOC-UP-015（DOC-143）修复 toC 孩子档案编辑清空年龄/性别/兴趣不持久化（前端显式 null + 后端 `updateProfileFields` 显式 SET 允许 null；`reports/toc-profile-clear-fields-2026-12-26.md`；后端全量 2633 测试 + 28 文件 261 测试 + tsc + build 通过）；TOC-UP-016（DOC-144）修复 toC 档案页保存/删除并发与过期编辑态（保存/删除在途锁与禁用、删除编辑中档案退出编辑态、列表请求序号；`reports/toc-profile-concurrency-guards-2026-12-26.md`；28 文件 264 测试 + tsc + build 通过）；TOC-UP-017（DOC-148）修复 toC 设备页解绑并发与列表刷新竞态（在途锁/解绑中状态/清旧错误、列表请求序号；`reports/toc-device-unbind-concurrency-2026-12-26.md`；28 文件 266 测试 + tsc + build 通过）；TOC-UP-018（DOC-150）修复 toC 隐私控制页删除在途重复提交与取消防重入；TOC-UP-019（DOC-151）修复 toC 成长观察页切换孩子请求竞态；TOC-UP-020（DOC-152）修复设备绑定提交并发与验证码生成竞态；TOC-UP-021（DOC-154）后端设备偏好清空可选字段显式 SET 允许置 null（后端全量 2634 测试）；TOC-UP-022（DOC-155）parent-h5 档案年龄前端校验；TOC-UP-023（DOC-156）档案昵称/兴趣长度前端校验；TOC-UP-024（DOC-157）设备解绑后关闭该设备偏好面板并失效在途偏好状态；TOC-UP-029（DOC-164）成长观察缺少 profileId 旧请求失效；TOC-UP-030（DOC-165）隐私页删除后迟到清单响应防护（`reports/toc-privacy-delete-concurrency-2026-12-26.md`、`reports/toc-assessment-route-race-2026-12-26.md`、`reports/toc-device-bind-concurrency-2026-12-26.md`、`reports/toc-preference-clear-fields-2026-12-26.md`、`reports/toc-profile-age-validation-2026-12-26.md`、`reports/toc-profile-field-limits-2026-12-26.md`、`reports/toc-unbind-pref-panel-reset-2026-12-26.md`；最终 28 文件 282 测试 + tsc + build + 覆盖率四维度 ≥80% 通过；2026-12-27 TOC-UP-032~037（DOC-167~172）后端隐私删除解绑 noRollbackFor、验证码原子消费、档案更新 0 行守卫、档案/设备页异步回调与绑定验证码重试；后端全量 2643 测试、parent-h5 28 文件 285 测试 + tsc + build + 覆盖率四维度 ≥80%（92.43/85.56/87.55/94.88）通过） | 可继续优化展示细节（行动卡文案等，非阻塞）；ToC 商用发布外部门禁见 `reports/toc-commercial-release-push-2026-12-26.md` |
| toC 本地 PostgreSQL 集成复核 | ✅ 2026-12-27 TOC-INT-001（DOC-173）：新增 `TocPostgresIntegrationIT`，隔离 PG15 + Spring 真实事务代理 5/5 通过（恢复出厂清空 server_url、档案更新 0 行、unbind 不回滚外层、隐私删除、偏好置 null）；回退 noRollbackFor 对照复现 UnexpectedRollbackException；48/50 迁移执行（跳过 pgvector V24/V30）；后端单测 2643 | 真实 Redis（Lua 消费/冷却）、pgvector 完整 Flyway 与 PG16/CI/远程环境复核待批准推送/环境就绪；详见 `reports/toc-postgres-integration-2026-12-27.md` |
| 硬件终端 | doing/101（HW-001~013）仍暂缓；ESP-IDF 安装需负责人执行/授权（红线 #5） | 服务端契约已就绪（多孩选择、voice/analyze、TTS/SSE、renew/nonce、隐私删除、清晰 4xx/401）；提醒负责人按 doing/101 启动硬件联调 |
| 设备首次上线信任边界 | `report/online` 首次免 token 自动注册；若设备码/SN 被抢先注册，后续绑定前存在凭证残留设计面（协议级） | 真实硬件量产/联调前建议评估 SN↔deviceCode 派生校验或配对证明协议增强（涉及协议与固件，不在本轮擅自改设计） |
| OpenAPI 快照 | ✅ 2026-12-20 TOC-UP-009（DOC-137）已刷新：`frontend/student-h5/src/__contract__/openapi.json` 121/93 → 192/139 paths/schemas（+71/-0，补齐 ToC/设备/家长端点）；隔离本机非生产后端实际控制器生成，`ContractOpenApiIT` 离线 5/5、student-h5 976 测试 + tsc 全绿 | 详 `reports/openapi-snapshot-refresh-2026-12-20.md`；隔离环境不等同生产依赖联调/上线验证 |
| 远程备份卷 `deploy_dbbackups` | ⛔ 运维动作 | 备份卷探测遗留 `deploy_dbbackups`；发版前设置 `BACKUP_VOLUME=mindsafe_dbbackups` 并确认备份 cron（涉及远程环境，本轮不部署/不改） |
| 其他既有挂起 | 生产数据仍下线（UAT 独立项目）；WAKE-012 真机、CTX-Agent 线上验证、RAG 知识库填充、量表施测、家长认证 filter 化等 | 维持既有冻结/待办口径，不阻塞本轮 toC 服务端测试 |

---

## 五、提交与下一步建议

- 本轮代码/测试/设计文档/报告已按原子提交本地提交（待负责人确认后推送）：
  - `fix(toc)`：账号/孩子 token 失效、隐私擦除 Redis/偏好、输出安全事件隔离、TOC 情绪标签、预警去重、评估趋势、参数校验等；
  - `fix(device)`：设备签名 nonce 防重放、偏好按绑定家庭下发、`config/pull` 边界；
  - `test(e2e)`：模拟器 64 项多场景扩展；
  - `docs(...)`：doing/102/100、BEACON、TASK-TRACKER、DESIGN-OVERVIEW、CHANGELOG、README、DEPLOY-GUIDE、测试文档与本报告。
- 待负责人确认后推送 `origin/main` 并观察 CI；如授权修复 CI 配置/升级 torch，可另开提交并复跑全链。
- 正式发布测试前建议按以下门禁顺序：
  1. 提供/确认短信通道、加密开关与法务口径（红线 #7）；
  2. 修复 CI 两项失败并确认 CI 全绿；
    4. 启动 doing/101 硬件联调（在 ESP-IDF 安装授权后），按 doing/100 §7.3 真机矩阵逐项验证；联调时重点验证 `voice/analyze` 真实录音、多孩选择、无网/断连重试、30 分钟使用限制、RED 安全回复与 TTS 静默（204）、nonce 签名全链路（可先 LOG 再 ENFORCE）。
- 提醒：根据 `design/doing/101` 与持久化待办，硬件终端编程目前暂缓；服务端 toC 全流程已达到可联调状态，后续可提醒负责人启动硬件实施。
