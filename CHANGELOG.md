## 变更记录

### 代码与测试

- fix(parent): 2026-12-26 档案页昵称/兴趣长度前端校验与解绑后偏好面板清理（TOC-UP-023/024，DOC-156/157）：`validateTocNickname` 增加 >50 拒绝、新增 `validateTocInterests`（空允许、>500 拒绝对齐后端），保存前校验不提交超长输入；`toc-devices` 解绑当前展开偏好面板设备成功后关闭面板、清空提示、复位加载/保存状态并递增请求序号失效迟到偏好响应；隔离 mktemp 副本完全 mock 红测 6 failed/69 passed → 定向 75 + parent-h5 全量 28 文件 280 测试 + tsc + lint(src) + build 全绿；无后端/API/schema 变更；未推送/部署/发布
- fix(parent): 2026-12-26 toC 档案页年龄前端校验（TOC-UP-022，DOC-155）：新增 `validateTocAge`（空值允许；非整数/小数/负数「年龄格式不正确」；越界「年龄需在 1-18 之间」），保存前校验避免 `Number("abc")`→NaN 序列化 null 静默清空年龄；隔离 mktemp 副本完全 mock 红测 5 failed/64 passed → 定向 69 + parent-h5 全量 28 文件 274 测试 + tsc + lint(src) + build 全绿；无后端/API/schema 变更；未推送/部署/发布
- fix(toc): 2026-12-26 后端 toC 设备偏好清空可选字段不持久化修复（TOC-UP-021，DOC-154）：`DevicePreferenceMapper` 新增 `updatePreferenceFields` 显式 SET 允许 volume/voicePersona/dialoguePref 置 null（WHERE 带 pref_id+family_account_id+device_code），`DevicePreferenceService.setPreferences` 更新分支改调之；隔离 mktemp 副本红测 service 2 failures → 后端全量 2634 测试（0 failures/2 skipped）BUILD SUCCESS；无 schema/API 路径变更；未推送/部署/发布
- fix(parent): 2026-12-26 toC 设备绑定提交并发与验证码竞态修复（TOC-UP-020，DOC-152）：绑定提交增加在途锁与按钮禁用/清旧错误（toC 家庭与校园模式），验证码生成 effect 增加取消标记/清理并重置旧验证码输入；隔离 mktemp 副本完全 mock 红测 1 failed/10 passed → 最终 parent-h5 全量 28 文件 269 测试 + tsc + lint(src) + build 全绿；无后端/API/schema 变更；未推送/部署/发布
- fix(parent): 2026-12-26 toC 成长观察页切换孩子请求竞态修复（TOC-UP-019，DOC-151）：加载请求序号保护数据/错误/加载态/周报降级标记，无 profileId 清旧数据并失效卸载后迟到响应；隔离 mktemp 副本完全 mock 红测 1 failed/5 passed → 最终 parent-h5 28 文件 269 测试 + tsc + lint(src) + build 全绿；无后端/API/schema 变更；未推送/部署/发布
- fix(parent): 2026-12-26 toC 隐私控制页删除并发与取消防重入修复（TOC-UP-018，DOC-150）：删除在途同步锁防重复不可逆删除请求，删除中禁用取消/确认按钮；隔离 mktemp 副本完全 mock 红测 1 failed/55 passed → 定向 56，最终 parent-h5 28 文件 269 测试 + tsc + lint(src) + build 全绿；无后端/API/schema 变更；未推送/部署/发布
- fix(parent): 2026-12-26 家长端 toC 设备页解绑并发与列表刷新竞态修复（TOC-UP-017，DOC-148）：解绑增加在途锁与「解绑中...」状态（防双击重复解绑）并清空旧错误，设备列表加载增加请求序号防迟到旧响应覆盖较新结果；隔离 mktemp 副本完全 mock 红测 2 failed/53 passed → 全量 28 文件 266 测试 + tsc + lint(src) + build 全绿；无后端/API/schema 变更；未推送/部署/发布
- fix(retention): 2026-12-26 删除权定时清理任务核对与过时说明更正（COMP-AUDIT-001，DOC-146）：核对 `DataRetentionCleanupJob`（`@EnableScheduling`/每日03:00/普通180天/高风险365天/撤回学生声纹记忆情绪日记优先清理/三类系统级审计）与 V47 `audit_logs.tenant_id` 可空迁移；更正 Job 注释与 `ConsentWithdrawalService` 撤回审计文案（V47 已可落库、撤回优先清理已支持）；隔离副本后端全量 2633 测试通过；未擅自改清理口径/对外文案，真实 DB 调度落库与 AI 生成内容标识待负责人/法务决策（红线 #7）
- test(scripts): 2026-12-26 消除 shell 单测固定 `/tmp` 路径写入（TEST-ISO-001，DOC-145）：`verify-metrics-sync-test.sh`、`verify-model-names-test.sh`、`verify-config-passthrough-test.sh`、`backup-common.sh` 改用 `mktemp` + trap 隔离日志/探针文件，移除固定 `/tmp/bc_probe.out` 写入与 `rm -f`；隔离副本原样运行 4/4 通过，固定 `/tmp` 路径运行前后均 ABSENT；无生产代码变更；未推送/部署/发布
- fix(parent): 2026-12-26 家长端 toC 档案页保存/删除并发与过期编辑态修复（TOC-UP-016，DOC-144）：保存/删除增加在途锁与按钮禁用/删除中状态（防双击重复创建/更新/删除），删除正在编辑的档案后重置编辑态与表单，列表加载加请求序号防迟到旧列表覆盖新结果；隔离 mktemp 副本红测 2 failed/50 passed → 全量 28 文件 264 测试 + tsc + lint(src) + build 全绿；无后端/API/schema 变更；未推送/部署/发布
- fix(toc): 2026-12-26 toC 孩子档案清空可选字段不持久化修复（TOC-UP-015，DOC-143）：编辑档案清空年龄/性别/兴趣时前端显式提交 `null`（原 `undefined` 被 JSON 丢弃），后端新增 `TocChildProfileMapper.updateProfileFields` 显式 SET 允许置 null（原 `updateById` 默认 NOT_NULL 跳过 null 列），WHERE 带 family_account_id 归属条件；隔离 mktemp 副本红测后端 2 failures/前端 1 failed → 后端全量 2633 测试（+2，0 失败，2 skipped）+ parent-h5 全量 28 文件 261 测试 + tsc + lint(src) + build 全绿；同步全项目隔离基线（四端 1521 tests + build、shell/firmware/voice 通过，tts 缺 dashscope 环境限制、Docker daemon 不可用）；无 schema/API 路径变更；未推送/部署/发布
- fix(parent): 2026-12-21 toC 登录页验证码/登录注册并发提交防护修复（TOC-UP-014，DOC-142）：获取验证码增加同步在途锁与发送中状态并清理既有倒计时定时器（防重复发送与多定时器递减/泄漏）；登录/注册共享在途锁并禁用按钮（防重复登录或登录在途并发注册）；隔离 mktemp 副本完全 mock 红测 3 failed/46 passed → 定向 49 + 全量 28 文件 260 测试 + tsc + build 全绿；无后端/API/schema 变更；未推送/部署/发布
- fix(parent): 2026-12-21 家长端同意管理页切换孩子授权状态竞态与二次确认残留修复（TOC-UP-013，DOC-141）：授权状态查询增加请求序号，仅当前孩子最新请求可更新状态/加载态；切换孩子重置二次确认，避免把对上一个孩子的确认状态用于新孩子；隔离 mktemp 副本完全 mock 红测 3 failed/17 passed → 定向 20 + 全量 28 文件 257 测试 + tsc + build 全绿；无后端/API/schema 变更；未推送/部署/发布
- fix(parent): 2026-12-21 家长端情绪周报多孩子切换串孩与空态显示修复（TOC-UP-012，DOC-140）：周报加载增加请求序号，只允许最新请求更新页面；切换孩子立即清旧周报/错误并进入加载态，修复迟到成功/失败覆盖当前孩子与切换失败残留上个孩子周报；无绑定孩子时初始 loading 改为按孩子数量判断以显示既有空态（原 BUG-P-P06-01 因 loading 恒 true 未生效）；隔离 mktemp 副本 red→green（红 4 failed/11 passed → 定向 15 passed / 全量 28 文件 254 测试 + tsc + build 全绿）；无后端/API/schema 变更；未推送/部署/发布
- fix(toc): 2026-12-20 toC 隐私控制页删除后跳转与失败处理修复（TOC-UP-011，DOC-139）：删除成功后隐藏删除入口、清本地会话并跳转登录页（原旧页未跳转）；删除请求失败不清会话/不跳转/不误报成功；跳转拒绝不误报删除失败并可重试；`clearTocSession` 同步抛异常显示清理失败警告并可重试（H5 存储静默失败不可检测限制已记录）；隔离 mktemp 副本完全 mock 红测→定向 46 + 全量 28 文件 250 测试 + tsc + build 全绿；无后端/API/schema 变更；未推送/部署/发布
- fix(toc): 2026-12-20 toC 家长端设备偏好面板修复（TOC-UP-010，DOC-138）：parent-h5 `toc-devices` 展开偏好时加载已保存 GET（原从未调用 GET、始终以默认值保存覆盖），按后端语义区分无偏好（10003 + `该设备无偏好设置`）与加载失败（失败禁用保存防默认值覆盖），请求序号防迟到 GET/旧保存响应污染新面板，同设备并发保存去重/保存期间锁定草稿/重开等待在途 PUT 后 GET；隔离 mktemp 副本红测→定向 43 + 全量 28 文件 247 测试 + tsc + build 全绿；无后端/API/schema 变更；未推送/部署/发布
- test(contract): 2026-12-20 刷新 OpenAPI 契约快照（TOC-UP-009，DOC-137）：隔离本机非生产后端由实际控制器 `/api-docs` 重新生成 `frontend/student-h5/src/__contract__/openapi.json`（121 paths/93 schemas → 192 paths/139 schemas，+71/-0，补齐 ToC/设备/家长端点）；`ContractOpenApiIT` 以 `mvn -o` 离线通过 5/5；student-h5 新增防过期断言（先红后绿），全量 78 文件 976 测试 + tsc 全绿；未连接生产/真实数据、未安装软件/配置凭据、未推送/部署/发布
- feat(toc): 2026-12-20 toC 家长端成长观察趋势/周报展示（TOC-UP-008，DOC-136）：parent-h5 新增 `tocAssessmentWeekly` 端点/类型/服务，成长观察页并行加载并展示近 4 周变化（周对比/4 周桶/30 天月报/观察条数）与本周成长周报（周期/highlights/持续兴趣/新发现兴趣），周报失败局部降级；parent-h5 28 文件 236 测试 + tsc + build 全绿
- fix(ci): 2026-12-20 CI 两项既有失败修复（DOC-135，负责人授权）：`backend-build-test` 固定 `runs-on: ubuntu-24.04`（`ubuntu-latest` 实测 ubuntu-26.04 无 `postgresql-client-16`）+ 输出 `pg_dump --version`；`voice-service` torch/torchaudio `2.6.0`→`2.10.0`（Dockerfile `2.10.0+cpu`）消除 CVE-2026-24747，同步 `deploy/scripts/prepare-funasr.sh`（官方 PyTorch CPU 源 extra-index、修复 funasr 版本约束未加引号）；`prepare-funasr-test.sh` 增加版本/引号断言；本地 voice-service pytest 56 passed/1 skipped、`torch 2.10.0 + torchaudio 2.10.0 + funasr 1.4.29` import/resample/fbank 冒烟通过；frontend Trivy 新暴露高危修复：parent-h5 `source-map-js` 1.2.1→1.2.2，student-h5 `adm-zip` 0.6.0→0.6.1 / `sharp` 0.35.0→0.35.5 / `source-map-js` 1.2.1→1.2.2（overrides + lock 同步；student-h5 975 tests、parent-h5 233 tests、双端 build 通过）；Docker Build Smoke 超时修复：voice/tts Dockerfile 增加 `APT_MIRROR`/`PIP_INDEX_URL` ARG（默认阿里云），CI `build-args` 切换为 `http://deb.debian.org`/`https://pypi.org/simple/`（北美 runner 实测阿里云 apt 44kB/s 致 35min 超时）；CI run 50627655671 全部 13 job success
- feat(firmware): 2026-12-20 ESP32-S3 终端固件全面实施（doing/100 Phase 2 / doing/101 HW-001~007/010/011，DOC-134）：新增 `sentence_splitter`（全角 `。！？；` 与 ASCII 标点、`，、` 不切、≥6 字合并、450 字上限、UTF-8 跨分片）+ `tts_player`（SSE token 回调分句入队、独立 16KB 栈播放任务、失败重试 1 次、abort 中断）；`protocol_utils`（emotionTag 保守映射/Luhn deviceCode 校验）；`board.c` 中文 UI 状态页 + Noto Sans SC OFL 字体子集（16px 1bpp 6,897 字符）+ 休息/拥抱/未绑定/孩子选择/录音倒计时；`device_client.c` 修复 `esp_http_client_perform` 响应被消费导致 JSON 为空（改 event_handler 捕获）+ TTS 二进制事件捕获 + PSRAM 16KB 响应缓冲 + config/pull 401 renew + 未绑定清理 + HTTP 状态透传 + SSE 读超时/半行 flush；`main.c` 状态机重写（休息态锁定输入、未绑定 deviceCode、多孩选择、心跳失败处理、会话身份清理、WiFi 单次初始化）；`sdkconfig.defaults` 主任务栈 16384；ESP-IDF 5.4.5 首次 `idf.py build` 通过（app 1,630,736 B / 4MB 61% 余量，merged-binary 0x710000 B，0 工程 warning）；`scripts/gen-device-code.py` + 设备码单测 8/8 + 固件宿主单测 63 checks（`tests/run_host_tests.sh`）
- fix(toc): 2026-12-20 toC 服务端发布就绪加固（DOC-133，TOC-UP-007）：新增 `TocAccountGuard` + `JwtAuthenticationFilter` TOC 主体状态/路径守卫（禁用账号 refresh 拒绝、删除后家长/孩子 token 立即失效、家长 token 仅限 `/api/v1/toc/**` 与 `/api/v1/auth/**`）；`TocDataEraser` 同步清理 Redis chat memory/session state/usage/预警去重键；`DevicePreferenceService` 偏好按设备+绑定家庭双条件下发、解绑/隐私删除清理并在 `config/pull` 限定 ONLINE_BOUND+ACTIVE FAMILY；`OutputSafetyReporterImpl` TOC 输出安全事件不通知学校教师、`TocAssessmentService` 排除 output_* 事件并按同档位变化判周对比方向；`ConversationServiceImpl` TOC 消息摘要情绪标签仅取本轮有效语音情绪（缺省 neutral，修复 nervous 保守映射致 L2 误报）；`TocGuardianAlertService` 滚动 1h 去重 + 发送失败释放键；`DeviceSecurityService` Redis nonce 10min 防重放；`TocFamilyService`/`DevicePreferenceService`/`TocDeviceController`/`TocAuthService` 入参校验（昵称≤50/年龄1-18/性别枚举/兴趣≤500/音色≤32/对话偏好≤64/手机号格式/验证码 5 次锁定/并发重复注册 400）与 `GlobalExceptionHandler` 406 映射；后端全量 **2631** 单测全绿；远程 UAT 重建 backend healthy、`voice-service` 启动 healthy 并实测 `/voice/analyze` 真实 ASR/SER，模拟器 `--wav` **PASS=64 FAIL=0**（含多孩选择/续期防重放/隐私删除令牌失效与偏好清零/Redis 残留 0；报告 `reports/toc-release-readiness-2026-12-20.md`）
- feat(toc): 2026-12-19 toC 儿童陪伴聊天助手 Phase B 服务端（doing/102，DOC-132）：新增 `AUX_TOC_001` 会话观察提炼 + `TocObservationService`（白名单清洗，写既有 profile `growth_track.toc_observations` ≤20 条与加密 `session_summary`，无新表/原文；TOC 跳过学校版摘要/画像/质量评估/长期记忆）；`TocAssessmentService` 增 `trends`（4 周桶/30 天月报/周对比）+ 完整周报 `GET /api/v1/toc/profiles/{profileId}/assessment/weekly`；`TocSupportPolicy` + `SessionState.tocSupportLevel/tocSessionMode` + `PromptAssemblyService` `support_guidance`/`mode`（L3/L4 安全优先覆盖玩法模式）；`SmsService.sendGuardianAlert` + Aliyun 专用模板配置（未配置拒绝误发）+ `MINDSAFE_SMS_LOGGING_ECHO_CODE`；`TocDataEraser` 按 sessionId 补删 `quality_scores`/`model_call_logs`；TOC 风险事件不再误发学校教师通知；`ConversationServiceImpl.endSession` 画像更新后 afterCommit 触发异步摘要、观察服务画像缺失不重建（防隐私删除竞态复活）；`AiConfig` 显式 LLM HTTP 超时（连接 10s/读 60s）+ 观察调用 30s；修复韧性维度 `coping_skills` 映射读取；后端全量 2600 单测全绿、远程 UAT 模拟器 PASS=46（报告 `reports/toc-phase-b-2026-12-19.md`）
- feat(toc): 2026-12-19 toC 服务端全流程完善 + 儿童陪伴聊天助手 Phase A（doing/100/102）：V50 TOC 保留租户（影子用户+监护人同意+隐私擦除）、设备 `dialogue/session`/`report/renew`/`config pull children`、`TocAuthService` 统一 SmsService（logging 回显）+ refreshToken + 手机号解密脱敏、`JwtTokenProvider` null tenantId 平台级 token 修复、`TocChildIdentityService` 显式 SET 支持性别置空、`TocDeviceService.requireFamilyDevice` + bind profileId 归属校验、`TocPreferenceController` 家庭设备归属校验；新增 `TOC_001` 陪伴提示词与 `PromptAssemblyService` TOC 分支（toB 零变化）、`ConfidentialityNotice.forTocGrade`、`SAF_002` 儿童陪伴合规项、`TocAssessmentService`/`TocAssessmentController`（成长观察 L0~L4）、`TocGuardianAlertService`（ORANGE/RED 家长预警+Redis 去重）与 `ConversationRiskProcessor` 接线；parent-h5 绑定入口/导航/性别/refreshToken/成长观察页；新增 `tests/e2e/toc-device-sim.py`；后端全量 2567 单测全绿、parent-h5 233 测试+tsc+构建通过、远程 UAT 模拟器 PASS=35（安全更新有效 DeepSeek Key 后验证真实模型回复）
- feat(firmware): 2026-12-19 官方网盘例程包 IDF5.4/5.1 逐文件比对复核，固件 BSP（12-speech_recognition `esp32_s3_szp.c/.h`）与 `format_wav.h`（04-audio_es7210）与官方 IDF5.4 包内容一致；硬件终端实施转入 doing/101 后续待办（DOC-130）
- feat(ai): DOC-083 doing/81 批次 B/C 实施（BA-14/15 + FA-10/12/14/15/17 + DA-12~15）：BA-14 recordMoodCheck 下沉 MoodCheckService（ToolboxController 编排瘦身）+ 请求体 DTO（MoodCheckRequest/Result）；BA-15 TenantContextTaskDecorator（提交时捕获 tenantId/systemScope → 子线程传播 → finally 清理，ThreadPoolTaskExecutor 生产装配 + 3 测试）+ stripCodeFence 收公共工具 TextUtils（OutputReviewService/MessageSummaryService 收敛，common 5 测试）；FA-10 SpeechRecognition 共享装配层（useVoiceInputPipeline/useVoiceCallMode 收敛 + fake-timers）；FA-12 RemoteConfig 删未消费键 + 每声明键有消费点测试；FA-14 VoiceStatusHint 收敛状态→文案映射（ChatRoom 双处接入）；FA-15 端点常量表 + apiContract 直接校验；FA-17 两接线 hook 补 fake-timers 测试；DA-12 $REMOTE_DIR 统一拼接（deploy.sh/service-manager.sh）+ verify-remote-dir-test.sh 12 断言；DA-13 nginx 双事实源消除（议决 a+b）：prod compose nginx 服务 + default-ssl.conf 死资产删除，default.conf/security-headers.conf 保留为 test/dev 活资产，deploy/nginx/host/ 宿主配置版本化位（含回填 README）+ deploy.sh sync_host_nginx（备份→上传→nginx -t 门禁→reload）+ verify-nginx-host-test.sh 16 断言；DA-14 config.yaml 兜底诚实化（tts 补 xiaoxing persona/neutral instruct + voice 补 9 情感标签最小矩阵 + 两服务启动契约 fail-fast `_validate_runtime_contract`，测试断言从空矩阵更新为最小矩阵并新增拒绝测试）；DA-15 entrypoint 感知 SER_ENABLED（false 时 REQUIRED_MODELS 剔除 emotion2vec，与 app.py 加载面一致）+ verify-ser-enabled-test.sh 12 断言（含 fixture 行为验证 A~D）；全量回归：后端 Maven 7 模块 BUILD SUCCESS + 前端 928/205/127（student-h5/teacher-web/parent-h5）+ Python 83/40+1skip + shell 十四件套全 PASS；同步修复既有基线缺陷 3 处（Achievements/EmotionDiary/RelaxationExercises 测试 mock 缺 THEMES export → importOriginal 保留真实 THEMES）

- feat(deploy): DOC-077 部署计时与监控模型（doing/80）：deploy.sh 12 步骤毫秒计时（precheck/detect/compile-backend/prepare-models/build-*/rsync/build-images/restart/smoke/nginx-check）+ 固定格式汇报（trap EXIT 统一出口，成功/失败均汇报，失败步骤自动推导为最后未完成步骤）+ 结构化日志 logs/deploy/deploy-<ts>.log（统计段 deploy_result/step_*_ms/signal 供基线解析）+ 监控模型（最近 10 次基线 mean/p90/max、绝对+相对阈值、OK/WARN/CRITICAL 信号，失败强制 CRITICAL）+ 自动修复完善（L2 rsync 降速自愈 / L3 builder 清缓存自愈 / L4 失败模式知识库 6 特征指引）+ .deploy-state 统计快照；新库 deploy/scripts/deploy-metrics.sh（独立可测）；tests/unit/scripts/deploy-metrics-test.sh T1-T12 全绿（纳入 CI 七件套自动拾取）
- feat(deploy): DOC-078 部署日志审计与回归分析（doing/81）：每次部署结束 trap EXIT 链第二步自动审计（与退出码无关，失败部署同样审计）——窗口解析最近 10 次 logs/deploy/deploy-*.log（dm_audit_parse）+ 回归规则表 R1-R6（R1 步骤耗时回归复用 dm_judge 且基线排除本次日志防自污染 / R2 成功率 <80% WARN <60% CRITICAL / R3 失败模式聚类 DM_DIAG_FEATURES 计数 ≥3 / R4 最近 5 次连续 3 次上升趋势变坏预警 / R5 非 OK 信号 ≥50% / R6 有汇报缺统计段 >2 出口链路异常）+ 主动修复（A1 日志轮转上限 50 份 / A2 步骤原因映射+知识库修复指引，不做自动回滚红线不变）+ 固定格式审计报告（全文落盘 logs/deploy/audit-<ts>.md gitignore + 终端摘要 5 行）；新库 deploy/scripts/deploy-audit.sh（依赖 metrics，SRP 独立可测）；deploy-metrics.sh 重构（dm_baseline 第三参 exclude + DM_DIAG_FEATURES 特征表与 dm_diagnose 循环化，dm_audit_cluster 同源消费）；tests/unit/scripts/deploy-audit-test.sh T1-T12 全绿（33 断言，纳入 CI 八件套自动拾取，metrics 38 断言无回归）
- feat(test): TEST-006 前后端契约测试三层防线（DOC-058）：L1 ContractOpenApiIT（端点全量入 OpenAPI，5 断言）+ L2 gen-openapi-snapshot.sh（快照 123 paths/93 schemas 入库）+ L3 前端契约测试（schemaValidator 22 + apiContract 26 用例）；修复 MoodCheckResult 契约漂移（effect→toolId/preMood/postMood/delta/level/needsAttention 对齐后端）

### 文档

- docs: 2026-12-26 生产环境技术复建、备份/恢复演练、安全加固与真实环境 UAT 复测记录（OPS-PROD-001，DOC-159，`reports/production-rebuild-ops-2026-12-26.md`）：远程 mindsafe 最新 `2b5039f1` backend/parent-h5 部署 healthy、回滚素材保留；备份卷 mindsafe_dbbackups + cron + 704K 备份校验 + 隔离恢复演练通过；logs/backups 700 等安全加固与外部头/401 核查；UAT smoke 32/32 + 模拟器 PASS=64；root/云/正式审批/数据清洁/异地备份阻塞登记；+ 同步 DEPLOY-GUIDE、design/04、BEACON、TASK-TRACKER、商用/发布就绪报告与 CHANGELOG
- docs: 2026-12-26 parent-h5 覆盖率门禁本地验证记录（TOC-COV-001，DOC-158，`reports/toc-parent-h5-coverage-verification-2026-12-26.md`）：隔离 mktemp 副本 `vitest run --coverage` 退出 0，Statements 91.39% / Branches 84.87% / Functions 86.93% / Lines 93.98% 均 ≥80%；+ 同步 design/05、TASK-TRACKER、BEACON 与 CHANGELOG
- docs: 2026-12-26 ToC 本地商用准备补齐报告（TOC-UP-023/024，DOC-156/157，`reports/toc-profile-field-limits-2026-12-26.md`、`reports/toc-unbind-pref-panel-reset-2026-12-26.md`）+ 同步 TASK-TRACKER、BEACON、design/12、design/05、发布就绪报告、商用准备报告与 CHANGELOG
- docs: 2026-12-26 ToC 本地商用准备补齐报告（TOC-UP-021/022，DOC-154/155，`reports/toc-preference-clear-fields-2026-12-26.md`、`reports/toc-profile-age-validation-2026-12-26.md`）+ 同步 TASK-TRACKER、BEACON、design/12、design/05、发布就绪报告、商用准备报告与 CHANGELOG
- docs: 2026-12-26 toC 商用发布推进报告（TOC-COMM-001，DOC-153，`reports/toc-commercial-release-push-2026-12-26.md`）：TOC-UP-001~020 完成度、外部门禁与下一步；+ 同步 TASK-TRACKER、BEACON、design/12、design/05、design/08、发布就绪报告、商用准备报告与 CHANGELOG
- docs: 2026-12-26 toC 隐私删除并发/成长观察切换竞态/设备绑定并发修复报告（TOC-UP-018/019/020，DOC-150/151/152，`reports/toc-privacy-delete-concurrency-2026-12-26.md`、`reports/toc-assessment-route-race-2026-12-26.md`、`reports/toc-device-bind-concurrency-2026-12-26.md`）+ 同步 TASK-TRACKER、BEACON、design/12、design/05、design/08 与 CHANGELOG
- docs: 2026-12-26 design/doing 专题核对与 doing/102 合并归档报告（DOING-CLEANUP-001，DOC-149，`reports/doing-cleanup-2026-12-26.md`）：doing/102 toC 儿童陪伴聊天助手技术范围完成 → 最终态并入主文档 01/02/03/05/06/07/08/09/10/12/13/15 并归档 `design/his/102_toC儿童陪伴聊天助手_升级方案与SPEC.md`，同步 DESIGN-OVERVIEW/STRUCTURE/TASK-TRACKER/BEACON/README/DEPLOY-GUIDE/DOC 引用；doing/100、doing/101 因 ESP32-S3 真机硬件与审批缺失保留不动并记录阻塞（无源码/API/schema 变更；未推送/部署/发布）
- docs: 2026-12-26 家长端 toC 设备页解绑并发/列表竞态修复报告（TOC-UP-017，DOC-148，`reports/toc-device-unbind-concurrency-2026-12-26.md`）+ 同步 TASK-TRACKER、BEACON、design/12、design/05、发布就绪报告、商用准备报告与 CHANGELOG
- docs: 2026-12-26 全项目商用准备评估、基线与推进计划（COMM-READY-001，DOC-147，`reports/commercial-readiness-2026-12-26.md`）+ 同步 TASK-TRACKER、BEACON、design/05 与 CHANGELOG：隔离副本基线（后端 2633 tests / 四端 1525 tests / 17 shell 套件 / voice 56 passed+1 skipped / 固件 63 checks；tts 缺 dashscope 9 failed、Docker daemon 不可用）；分域完成/阻塞/待验证、优先级/依赖/关键路径/验收标准/人日估算；外部阻塞与不确定性全量登记
- docs: 2026-12-26 合规核对报告（COMP-AUDIT-001，DOC-146，`reports/compliance-retention-and-ai-label-audit-2026-12-26.md`）：删除权定时清理任务核对（代码/配置/迁移/单测证据 + 真实 DB 未验证边界）与 AI 生成内容标识现状核对（多端缺口 + 待负责人/法务决策选项）+ 同步 design/07、TASK-TRACKER、BEACON、design/05 与 CHANGELOG
- docs: 2026-12-26 shell 单测固定 `/tmp` 写入治理报告（TEST-ISO-001，DOC-145，`reports/test-shell-isolation-hardening-2026-12-26.md`）+ 同步 TASK-TRACKER、BEACON、design/05 与 CHANGELOG
- docs: 2026-12-26 家长端 toC 档案页并发/过期编辑态修复报告（TOC-UP-016，DOC-144，`reports/toc-profile-concurrency-guards-2026-12-26.md`）+ 同步 TASK-TRACKER、BEACON、design/12、design/05、发布就绪报告与 CHANGELOG
- docs: 2026-12-26 toC 孩子档案清空可选字段修复报告（TOC-UP-015，DOC-143，`reports/toc-profile-clear-fields-2026-12-26.md`）+ 同步 TASK-TRACKER、BEACON、design/12、design/05、发布就绪报告与 CHANGELOG
- docs: 2026-12-21 toC 登录页并发提交防护修复报告（TOC-UP-014，`reports/toc-login-concurrent-submit-2026-12-21.md`）+ 同步 TASK-TRACKER、BEACON、design/12、design/05、发布就绪报告与 CHANGELOG
- docs: 2026-12-21 家长端同意管理页切换孩子状态竞态与二次确认残留修复报告（TOC-UP-013，`reports/toc-consent-child-switch-state-2026-12-21.md`）+ 同步 TASK-TRACKER、BEACON、design/12、design/05、发布就绪报告与 CHANGELOG
- docs: 2026-12-21 家长端情绪周报多孩子切换串孩与空态显示修复报告（TOC-UP-012，`reports/toc-report-child-switch-race-2026-12-21.md`）+ 同步 TASK-TRACKER、BEACON、design/12、design/05、发布就绪报告与 CHANGELOG
- docs: 2026-12-20 toC 隐私控制页删除后跳转修复报告（TOC-UP-011，`reports/toc-privacy-post-delete-navigation-2026-12-20.md`）+ 同步 TASK-TRACKER、BEACON、design/12、design/05、发布就绪报告与 CHANGELOG
- docs: 2026-12-20 toC 设备偏好面板修复报告（TOC-UP-010，`reports/toc-preference-panel-fix-2026-12-20.md`）+ 同步 TASK-TRACKER、BEACON、design/12、design/05、发布就绪报告与 CHANGELOG
- docs: 2026-12-20 OpenAPI 契约快照刷新报告（TOC-UP-009，`reports/openapi-snapshot-refresh-2026-12-20.md`）+ 同步 TASK-TRACKER、BEACON、design/05、toc-parent-trends-weekly、toc-release-readiness、toc-full-flow 与 CHANGELOG
- docs: 2026-12-20 toC 家长端成长观察趋势/周报展示报告（TOC-UP-008，`reports/toc-parent-trends-weekly-2026-12-20.md`）+ 同步 doing/102、TASK-TRACKER、BEACON、DESIGN-OVERVIEW、design/12、发布就绪报告与 README/CHANGELOG
- docs: 2026-12-20 远程 UAT voice-service 镜像同步升级验证记录（`reports/ci-remediation-2026-12-20.md` §五 + BEACON/TASK-TRACKER/doing/102/DEPLOY-GUIDE）：torch/torchaudio 2.10.0+cpu、image fc20d638d441、healthy/health UP/真实 WAV analyze 200、旧镜像回滚 tag 保留
- docs: 2026-12-20 CI 两项失败修复报告（DOC-135，`reports/ci-remediation-2026-12-20.md`）+ 同步 BEACON/TASK-TRACKER/DESIGN-OVERVIEW、design/04、doing/102、DEPLOY-GUIDE 与发布就绪报告
- docs: 2026-12-20 硬件终端固件实施与首次编译报告（DOC-134，`reports/hardware-terminal-implementation-2026-12-20.md`）+ 同步 doing/100/101、TASK-TRACKER、BEACON、DESIGN-OVERVIEW、firmware README、README/CHANGELOG/STRUCTURE 与 THIRD_PARTY_NOTICES（字体 OFL）
- docs: 2026-12-20 doing/102 发布就绪加固与多场景验证报告（DOC-133，`reports/toc-release-readiness-2026-12-20.md`）+ 同步 doing/102 §四quinquies、doing/100 §4.5 加固补充、BEACON/TASK-TRACKER/DESIGN-OVERVIEW、README/CHANGELOG/DEPLOY-GUIDE 与测试/架构/家长端文档基准数（后端 2631、模拟器 PASS=64、voice-service healthy）
- docs: 2026-12-19 doing/102 Phase B 服务端实施报告（DOC-132，`reports/toc-phase-b-2026-12-19.md`）+ 全面同步主设计文档 01/02/03/04/05/06/07/08/09/10/12/13/15、BEACON/TASK-TRACKER/DESIGN-OVERVIEW、README/CHANGELOG/DEPLOY-GUIDE 与 doing/102 §四ter/§四quater
- docs: 2026-12-19 doing/101 硬件终端后续待办（DOC-130）+ doing/102 toC 儿童陪伴聊天助手升级方案与 SPEC（DOC-131）；全面同步设计文档（01/02/03/04/05/06/07/08/09/10/12/13/15）、BEACON/TASK-TRACKER/DESIGN-OVERVIEW、README/STRUCTURE/DEPLOY-GUIDE、doc/NST-HW-02 与 reports/toc-full-flow-2026-12-19.md
- docs: doing/81 架构深化候选清单第四轮合并归档（DOC-084）：批次 A~C + FA-16 全部闭环最终态并入主文档 03（§2.3·§3.3·§5.3）/ 04（§3.1·§5.2·§5.6）/ 05（§8.6.1）/ 06（§3.1·§4.0·§5.2·§5.2.1）/ 08（§2.5）/ 09（§3.9）/ 10（§6.2）/ 11（§13.3），各主文档头部追加 2026-08-08 同步行；归档 design/his/81_架构深化候选清单第四轮（与 his/81 部署审计同号异题，文件名可区分）；DESIGN-OVERVIEW v6.12 + BEACON 演进日志 + TASK-TRACKER 头部登记
- docs: doing/81 批次 B/C 实施完成登记（DOC-083）：doing/81 状态行 + §5 状态段更新（批次 B FA-10/12/14/15 + BA-14 + DA-12/13/14、批次 C BA-15 + FA-17 + DA-15 全部闭环）；冻结主文档事实同步（design/04 七处 default-ssl.conf/compose nginx 旧引用改为宿主 nginx.conf 事实 + deploy/nginx/host/ 版本化位与 sync_host_nginx 流程、design/07 一处 TLS 行、STRUCTURE.md 目录注释）；BEACON 演进日志 + 头部、TASK-TRACKER 头部登记；doing/81 批次 B/C 实施完成待合并归档

- docs: doing 子文档合并归档（DOC-082）：doing/80 深度审计问题清单第四轮（develop 线，批次 A~D + R-1/R-2/R-4/R-7 + FA-16 全部闭环）最终态并入 02（D-12）/ 04（D-01·R-1·R-2·D-02·D-10·D-13·D-19）/ 05（D-06·R-4）/ 06（B-05·B-07）/ 11（R-7），归档 design/his/80_深度审计问题清单（与 his/80 部署计时同号异题，文件名可区分）；合并前同步修正 6 处缺口（design/04 引用消歧 + 七件套 + D-02 恢复行、design/06 阈值残留删除、design/11 WB-002 改述）；DESIGN-OVERVIEW v6.11 + BEACON 演进日志 + TASK-TRACKER 头部登记

- docs: doing 子文档合并归档（DOC-078）：doing/81 部署日志审计与回归分析（部署审计标准化）最终态并入 04 §5.9（审计模型/规则表 R1-R6/报告格式/修复分级/测试），归档 design/his/81；DESIGN-OVERVIEW v6.8 + BEACON 演进日志 + TASK-TRACKER 头部登记

- docs: doing 子文档合并归档（DOC-059）：doing/58 O 专题过度设计收敛分主题并入 03 §2.7/04 §6·§8/06 §3.3/10 §2.6·§2.12，doing/59 前后端契约测试并入 05 §8.6，归档 design/his/；DESIGN-OVERVIEW v5.2（新增 §2.3 已合并子文档对照、冻结区扩展至 12 份）+ BEACON 演进日志 2026-08-05 + TASK-TRACKER 登记

- docs: DATA-005 研究数据脱敏导出方案定稿并冻结归档（design/frozen/62）：架构审查产出 4 深化候选（导出管线/伪名化模块/加密接缝/保留豁免）+ 主 Seam（ExportRequest→ExportResult），台账 DATA-005 两处登记置 🔒 冻结（解冻触发=启动学术合作/IRB 合规前）

- docs: O 专题过度设计收敛实施完成闭环登记（DOC-057）：S1~S5 + OD-007 落地 + TEST-007/UX-006 完成 + 全量回归 1529 用例绿（doing/58 §11、TASK-TRACKER §26/27、design/04 §8、06 §3.3、his/46/50/57）
- docs: DOC-055 A/C/D/E 闭环登记+文档落点同步（04/06/09/10） (8049519)
- docs: 设计文档一致性全面核对（DOC-053）：2026-08-02 以来提交同步 6 份文档 (3641dcb)
- docs: 新增 doing 子设计文档工作流规则（design-document-management） (06d6ca9)
- docs: 设计文档整体规整（DOC-025/026）+ fix-13 全面同步更新（DOC-052） (650cac6)
- docs: TASK-TRACKER TEST-001 更新（整体行覆盖率 84.3% 实际达成） (471b889)
- docs: ESC-001 转人工升级与学生安全模式专题设计产出并冻结（design/frozen/58） (3ad8eef)
- docs: 反向审计修正 design/02 与 design/18 共 4 处状态偏差 (0d80e18)
- docs: 审计修复 15 篇设计文档 37 处过时状态描述 (e063320)
- docs: 修复编号冲突（56→57）+ 设计文档全面一致性更新 (2326152)
- docs(design/56): 配置统一纳管v2更新 + fix: remote声纹阈值回退0.55 (07d5f20)
- docs: 设计文档全面对齐代码实现（声纹remote/TTS模型/ASR-SER解耦） (aa5b680)
- docs: 文档同步 7/29-31 变更（design/25 v2.2 + design/33 v2.2 + BEACON 状态更新） (d6edccf)
- docs: TASK-TRACKER 新增 AUTH-040 监护人同意 SMS 闭环远期任务 (4169f01)
- docs(33): 新增第八章「SIT 环境数据准备」+ init-school.sh 参数化 (7c43e2e)
- docs: 全面更新产品功能说明+测试培训手册，删除TEST-GUIDE (43192bf)
- docs(design/32): 商用发布前置待办深化——审计修复收官确认+COMP-002路线更新+门禁收敛 (83fe8b2)
- docs(31): 等保二级重评——代码类整改全部完成，剩余仅运维/采购/制度文档 (7b478c8)
- docs(tracker): fix-11 文档同步（TEST-001/TEST-005 状态更新 + 等保 31 进度） (df90515)
- docs(reports): UAT缺陷修复报告-20260723（10项修复/6项待复测/部署项/新功能定级） (50a070f)
- docs(tracker): §二十五 UAT反馈8项新功能登记为backlog并定级(UATF-001~008, P0学生CRUD/个人中心) (4f63b53)
- docs(compliance/kb): COMP-010 违规扫描报告+doc只读警示 & 首批入库语料62条（已审核）+STRUCTURE data/约定+TRACKER同步 (26a8afd)
- docs(design): 13项决策落档修订（33篇深化收官，BEACON 决策 #21）+ design/13 非诊断表述修复（COMP-010 传导） (0efa1e0)
- docs(design): 新增 design/45-53 + docs 目录整合（54/55）+ BEACON/TRACKER 同步 (02d1450)
- docs(design): 新增 design/34-44 设计文档 + DESIGN-OVERVIEW v3.2 + TASK-TRACKER/BEACON 同步 (09f2d0f)
- docs(design): 学生端登录页三风格交互 Demo 入库（design/demo/） (cf43477)
- docs: 新增测试培训手册 + 产品功能说明 v2.0 + 设计文档一致性核对 (0860320)
- docs: 新增 design/32 商用发布前置待办清单（合规/法务/配置，非开发） (063a234)
- docs: COMP-001~004 + BIZ-002/003 等商务法务事项独立为「十八、商务与法务待办」 (c58ccb8)
- docs: TASK-TRACKER 更新（OPS-001/002, TEST-005, AI-006 标记完成） (3140759)
- docs: TASK-TRACKER 更新（Sprint D + E 部分任务标记完成） (636fa78)
- docs: TASK-TRACKER Sprint C 全部标记完成（AI-003/005/008 + DATA-001~004） (df78943)
- docs(tracker): sync PROF-010~015+019 status to completed (df7b206)
- docs(design): add design/30 product optimization roadmap + design/29 (0b635b5)
- docs: 确认试用准入 D1-D4 决策 + 新增告知同意条款(design/22) + 咨询师凭证与设密机制 (6c3e62c)
- docs: 新增认证与试用准入设计 + 同步内容安全审查至设计文档 + 立文档代码一致底线规则 (73b94de)
- docs(design): M3 学生端全感官交互设计方案（视觉主题 + TTS + 情感语音） (f7cda4f)
- docs(design): M2 语音情感分析（SER）设计方案 (75c8a47)
- docs: 详细设计细化 - 新增 Prompt 模板库/界面详设/端到端流程，增强 API DTO (09964aa)
- docs: 设计细化至开发实施级别 (a206d64)
- docs: 15份设计文档整合 + 目录结构精简 (1b12a0b)
- docs: 设计文档 docx→md 整合启动，原始 docx 归档至 design/his/ (25d5daa)
- docs: 技术栈选型定案（BEACON 决策 #5-7） (b8e84af)
- docs: 新增 STRUCTURE.md / BEACON.md / README.md 项目约定文档 (0d59377)

### 新功能

- feat(scripts): E5 提交粒度规范（check-commit+.gitmessage 模板） (2fc13a7)
- feat(scripts): E3 文档数字防漂移校验（脚本+6 用例） (fc70bdc)
- feat(scripts): E2 迁移回滚演练（V28~V33 rollback 补齐） (60ef6de)
- feat(scripts): E1 changelog 自动化（脚本+15 用例+初始 CHANGELOG） (bbc5332)
- feat(risk): A2 风险结构化评分落库（V33 risk_score+reason_codes） (15be07a)
- feat: 冻结审计优先级推进 F-1~F-3/G-1/G-2 全部落地（TDD，全 reactor 1045 测试绿，新模块覆盖率 87%~100%） (890c72f)
- feat: 13/20 两篇设计文档深度审计修复（6 处文档滞后同步 + 5 包测试补齐至 80%+ + TASK-TRACKER §二十六缺口登记） (ef71562)
- feat: 9 篇设计文档深度审计修复（SAFE-202 四决策召回/CBT 接线/知识审核/embedding 配置 + 测试补齐 80% + 文档同步） (e0152b2)
- feat(config): 配置统一纳管 CFG-001~008 全量实施（TDD） (67b2ce3)
- feat: ASR与SER解耦-dashscope模式下也启用本地emotion2vec情感分析 (77cfa5d)
- feat: 方言功能v4重构 + 配置统一纳管设计(design/56) (595e349)
- feat(tts): 方言条件启用+原生方言音色+小太阳情感Instruct (1879610)
- feat(ops): 新增service-manager.sh服务启停管理器 (32a64a9)
- feat(tts): 7音色矩阵 + 方言条件启用（design/56） (a82ef2a)
- feat: 会话级个人信息结构化记忆 + 唤醒模式气泡修复 (9200b83)
- feat: 对话上下文主Agent - 结构化上下文简报/滚动摘要/情绪旅程/主题线索 (c9121a8)
- feat: 声纹登录交互优化——CosyVoice音色+复述式引导 (c21091d)
- feat(wake): 语音模型加载显示下载进度百分比，避免用户以为卡死 (6bc3cbf)
- feat(voiceprint): 双模式声纹识别支持 local/remote (e6f86ab)
- feat(voice): FunASR模型宿主机缓存 + BuildKit pip加速 + 条件化轻量部署 (9340c6b)
- feat(voice): ASR双引擎架构 + 前端authFetch统一认证 (6630be3)
- feat: P0+P1 接线批次收官（脱敏/审计/监护同意/租户隔离） (2678de6)
- feat(ux): 共享 Pad 五项体验与隐私改进 (e9a647b)
- feat(ui): 波波吐泡泡话语气泡童趣化 + 悬浮球拖拽体验优化 (9e3c2e8)
- feat(auth): 声纹登录改为按钮显式触发 + JWT voice_credential 90 天凭证 (7df53ef)
- feat: deploy.sh支持voice-service自动部署（--voice/自动检测/回滚） (4d3cf2b)
- feat: TTS接入阿里云CosyVoice + DeepSeek V4关闭思考模式 (0fdd71f)
- feat(student-h5): 悬浮可拖拽语音按钮 + 语音唤醒诊断增强 + TTS快速降级 (02e8740)
- feat: P1孤儿组件接线 + 核心链路集成测试 + 测试指导手册 (a0e023a)
- feat: 孤儿组件接线（P0+P1 全量），消除 Spring DI 不可达 Bean (ae1105d)
- feat(quality): EMP-201 共情「命名-确认-容纳」结构评估器（第三档 P1 全清） (171c7e2)
- feat(teacher): WB-001/002 教师工作台首屏接线 + 学生详情页服务端角色裁剪 (29cb502)
- feat: P1+P2 全批次完成（507→628 测试全绿） (cde0296)
- feat: 第二档 P0 对话产品力 7 项任务完成（ORCH/PEVAL/PROF/MEM/VCL/TMATCH/SCALE） (c83d635)
- feat(safety/kb): P0 安全档五项落地（RISK-201/202、SAFE-201、COMP-009、KB-101） (5f9be1c)
- feat(student-h5): 登录页三主题风格落地（WAKE-013） (97ceacf)
- feat: deploy.sh 增量部署（git diff 变更检测 + 选择性构建/重启） (b355857)
- feat(test-001): 后端单测覆盖率提升（+30 用例） (7a81e66)
- feat(test-003): E2E 冒烟测试扩展至 30+ 用例 (05ebc43)
- feat(test-002/ux-001): 前端 Vitest 组件测试 + onboarding 优化 (1e5024e)
- feat(test-004/001): k6 性能压测 + 新服务单测补充 (b2783d3)
- feat(student-h5): 声纹识别登录 Phase 1 — 本地声纹采集+比对+唤醒词触发 (0150dba)
- feat(ops-001/002 + test-005 + ai-006): CI/CD 流水线 + RAG 知识库 (e83ed9e)
- feat(student-h5): 共享 Pad 登录页重构 — 每次打开必须认证 (6f4c984)
- feat(perf-004/ops-007): Redis 缓存策略 + 多环境配置 (2c64d75)
- feat(ops-005): 数据库自动备份脚本（pg_dump + 校验 + 异地 + 恢复） (6698c37)
- feat(perf-001/002): LLM 超时降级 + 数据库索引优化 (18ec893)
- feat(biz-001): 多租户生产化（一键开通+状态管理+健康检查） (6fa43b9)
- feat(comp-005/006): 敏感数据加密 + 审计日志增强 (88168f2)
- feat(data-001/002/003): 数据分析三件套（干预效果+成长轨迹+校级报告） (e29efe2)
- feat(ai-005): Prompt 版本管理与 A/B 测试框架 (c6b0b66)
- feat(data-004): 预警追踪闭环（处置→回访→评估完整生命周期） (8ba1443)
- feat(ai-003): 教师端质量监控 API（评分列表+AI统计+抽检回放） (6c6d24a)
- feat(ai-008): 长期记忆增强——跨会话关键事件提取 + Prompt 回注 (49533f1)
- feat: Sprint B 完成 — PROF-016~018 + AI-001/002 + OPS-004 (9b8c6fa)
- feat(ai): AI-004 multi-model fallback with auto-degradation (488d577)
- feat(infra): OPS-003 structured logging with JSON + traceId (7d4161e)
- feat(infra): Sprint A - backup, JaCoCo, CI enhancement, security assessment (69de1ba)
- feat(profile): implement PROF-010~015+019 age-adaptive profiling (54c18a8)
- feat: 语音唤醒+冷场处理+音色人设三合一（design/28） (ba57312)
- feat(student-h5): 波波小精灵品牌固化与宠物交互升级（design/27） (0e90647)
- feat: 家庭码认证关联体系（FAM-001~007） (094b399)
- feat: 商用部署就绪 + 认证体系加固 (a13d214)
- feat: 家长端 H5 完整实现（PARENT-001~005） (e70a4be)
- feat: 完成心理画像+认证优化+合规加固全部开发任务 (d534052)
- feat: 性别个性化 + CI/CD 工作流 + 生产部署配置 (7fc75ef)
- feat: Phase 1 AI引擎生产化 + Phase 2 后端API补全 (1eadb7b)
- feat: P0 试用准入最小集实现 (2b39af4)
- feat(safety): AI 内容安全审查体系（双层输出审查 + 输入 PII 脱敏） (9ec5278)
- feat(student-h5): 情感化字体排印 - AI回复随孩子情绪变化字号/字重/底色/入场动效(语音情绪优先会话情绪兜底) + 儿童化圆体标题与伙伴漂浮 + 源泉圆体@font-face平滑回退 (e19db90)
- feat(student-h5): 微信式按住说话交互(按住录音/松手发送/上滑取消) + 麦克风预热秒开 + 安卓TTS音频路由修复(播放时释放麦克风防走听筒) + 风险处理指令不再展示给学生 (607a838)
- feat(m3): 全感官交互实现（TTS语音播报 + 视觉主题 + 情感音色 + 设置面板） (a1d757e)
- feat(student-h5): Pad 横屏 + 手机竖屏双布局适配 (4ad4407)
- feat(voice): M2 语音情感分析全链路实现 (76b9cc2)
- feat(student-h5): 语音输入支持（Web Speech API） (0cc484c)
- feat(frontend): 学生端 H5 + 教师端 Web 前端 (ef8aa2c)
- feat(notify): 预警通知服务 - 风险事件触发教师站内通知 (7f5c7df)
- feat(auth): JWT 认证模块 - 登录接口 + JwtFilter + Security 配置 (47aa42c)
- feat(domain): 数据持久化层 - Entity/Mapper/UuidTypeHandler + 会话/风险事件落库 (106b347)
- feat(risk): M1 风险关键词识别服务 + 对话流集成 (15bcc2c)
- feat(ai): 多轮对话记忆（MessageWindowChatMemory）+ 修复 SessionState 计数 bug (5fb0bba)
- feat(api): 全局异常处理器 + Security 基础配置（M1 放行） (e5413f5)
- feat: M1 对话核心链路（Controller → Service → Spring AI 流式） (793e061)
- feat(common): 统一响应体 ApiResponse + 错误码 ErrorCode + 业务异常 BizException + 分页 PageResponse (bf34318)
- feat(backend): M1 Maven 多模块骨架 + Docker Compose + Flyway 迁移 (24c8c12)

### 测试

- test(e2e): E4 smoke 断言 28→31 补齐（TTS/会话历史） (6da17e2)
- test: P1 后端全量验证收官（1443 测试全绿 + 整体行覆盖率 84.3% 过 80% 门禁） (f9406ee)
- test(student-h5): 前端单元测试覆盖率提升至≥80%（552 tests, 39 files） (461faf4)
- test: PasswordPolicyService 单元测试 (2cc5edc)
- test(risk): RiskDetector 单元测试 53 用例 + 否定检测优化 (4de5924)

### 重构

- refactor(tts): D 僵死清理（languageMode 废弃链路+死环境变量） (1f53246)
- refactor(api): C3 聚合下沉 service（TeacherQuality/Platform） (bfa5c6f)
- refactor(api): C2 controller 层魔法值常量替换 (919a1ab)
- refactor(service): C2 散落魔法值替换为实体常量（15 处） (a306290)
- refactor(domain): C2 实体状态/类型常量（7 实体+一致性测试） (ff2f162)
- refactor(student-h5): A4 唤醒开关状态抽取 useWakeEnabled hook (36c72fa)
- refactor: 方言改为独立维度，去掉dialectCapable限制 (a0222a7)
- refactor: 架构审计修复 P1-5/P2-3 + 前端健壮性增强 (f14cf3b)
- refactor: 技术栈由 Python 改为 Java（决策 #5/#8/#9） (9c6b890)
- refactor: 重组目录结构，统一文档与脚本归宿 (29154b4)

### 修复

- fix(voice): C4 异常吞没留痕（损坏声纹跳过/thinking 降级日志） (b35bef6)
- fix(conversation): A3 会话个人条目容量上限防状态膨胀 (7db6b26)
- fix(ai): A1 租户上下文异步传播边界（OutputReviewService 异步留痕失效修复） (a929fcb)
- fix: 剩余审计问题全部闭环（fix-13，16 项） (bd9d215)
- fix(deploy): CD门禁/压测/冒烟/超时/监控/nginx/路径统一 + deadcode清理 (e173df7)
- fix: P1 前端 4 项修复闭环（CSP×WASM/大屏恒 0/PDF 张冠李戴/WS token 入日志） (62bb542)
- fix: P1 后端 7 项修复闭环 + api 模块 18 个 Controller 测试补齐（api 310 测试全绿） (612ef65)
- fix: 审计二轮 16 项全部闭环（租户上下文/部署链密钥对齐/验证码防爆破 + 前端测试与 CI 覆盖率门禁 + N+1/事务/TTS 耗时日志，全量 710 后端 + 708 前端测试绿） (8983862)
- fix: 深度审计 15 项问题全部闭环（P0 安全门禁/事务/RAG 主线化 + 部署链/安全收敛/端侧模型投放 + teacher-web 类型化与测试 + 工具箱内容包，全量验证 1061+688 测试绿） (88a8a7b)
- fix: 审计问题全量修复（安全/可靠性/部署/清偿） (d30bc00)
- fix: TTS模型从v3.5-flash改为v3-flash修复所有音色418错误 (547d67c)
- fix: 声纹验证阈值降至0.55+添加匹配分数日志 (56f37dc)
- fix: 声纹登录vpMode闭包过期导致首次验证走错分支 (09396d2)
- fix: 声纹verify接口缺租户上下文导致500 (15dcd89)
- fix: JsonbTypeHandler全局注册污染所有String参数导致登录500 (3740d26)
- fix: 声纹录入失败时给用户可见错误反馈 (9f634d5)
- fix: remote声纹enroll失败-jsonb类型转换缺失 (1a3974c)
- fix: Nginx配置对齐生产环境，sw.js/index.html禁止缓存 (a00b9e4)
- fix: remote模式声纹录入后登录页无法识别已录入状态 (2ff1176)
- fix(tts): 修复切换音色+方言后永久降级为机械语音 (3c38ea4)
- fix(tts): synthesize-stream改用StreamingResponseBody修复404 (391be79)
- fix(tts): synthesize-stream 透传 dialect + SettingsPanel 方言 fallback (ae2fa54)
- fix(ui): 登录页模型加载完成后显示绿色'语音引擎已就绪'提示(3s后自动消失) (55eb1a8)
- fix(deploy): deploy.sh增强4项防御性改进 (3e7231a)
- fix(db): V10→V29迁移脚本重编号(develop已占用V10-V28) (aacb156)
- fix(db): V10迁移脚本补加users.dialect列(develop遗漏) (9941227)
- fix: useVoicePersona selectedDialect类型标注(unknown→string|null) (7b38539)
- fix: TtsController流式端点补齐dialect参数(合并后签名适配) (8941579)
- fix: 修复94个TypeScript类型错误确保生产构建通过 (5a108ac)
- fix: 占位符昵称检测 + 前端测试全量修复(549/549) (3a58654)
- fix: 关闭唤醒后麦克风仍占用 + 静态资源404 (65c0ec9)
- fix: 唤醒词Whisper幻觉过滤 - 提高静音阈值+重复字符检测 (7661d0e)
- fix: 设置面板切换音色后对话TTS不变 - 状态隔离bug (83d133d)
- fix: 语音唤醒对话中句子被截断 - 改用continuous+防抖模式 (4152297)
- fix: SettingsPanel API路径重复拼接导致500 (f2665ad)
- fix: 修复唤醒词转写崩溃 - remoteHost必须为绝对URL (36ff656)
- fix: PC端语音交互三问题修复（唤醒延迟/转写气泡/TTS滞后） (ee2d47f)
- fix: 声纹登录缺少租户上下文导致SQL被拒绝(M1-003) (c2cfc05)
- fix: 禁用ORT高级图优化——修复TransposeDQWeightsForMatMulNBits崩溃 (392a098)
- fix: 架构审计修复（文档失实/事务安全/JDK25测试兼容） (4edb002)
- fix: 语音引擎错误信息传递到UI——添加error字段 (aa5ebb6)
- fix: 修正SIMD检测WASM二进制——原字节序列格式错误导致所有浏览器误判 (67fb0c8)
- fix: 不支持提示文字改为白色高对比度 (5d0deb3)
- fix: 浏览器不支持SIMD时显示友好提示而非隐藏 (bb6e537)
- fix: SIMD/SAB不支持时静默降级——不显示错误横幅+隐藏声音按钮 (aa1102c)
- fix: 根治WASM TypeError——弃用asyncify变体+入口SW清理 (a184b4b)
- fix: ORT单线程模式(numThreads=1)避免pthread Worker创建失败 (5a95baf)
- fix: 根治模型加载100%后失败——添加COOP/COEP头启用SharedArrayBuffer (a81dbf4)
- fix: useSyncExternalStore快照引用稳定化，修复EmotionSelect无限循环崩溃 + 声纹模型下载进度UI (c39354a)
- fix: 设置env.remotePathTemplate='{model}/'修复自托管模型404（默认模板带/resolve/main/导致路径错误） (3d5c803)
- fix(voiceprint): enroll模式由调用方统一处理存储，避免overlay与SettingsPanel双重调用API (a2565d5)
- fix(flyway): V27版本冲突，voiceprint_embeddings改为V28 (ce2331c)
- fix: 声纹模型加载方式从pipeline改为AutoModel+AutoFeatureExtractor (5c6e399)
- fix: 声纹改回专用wespeaker模型+同源加载 (7c29c18)
- fix: 修复声纹录入死循环+语音唤醒开关+模型加载源 (5f3f815)
- fix(voiceprint): 区分模型加载失败与静音——避免'没有听清'死循环 (b658b98)
- fix(deploy): rsync 排除 models/ 目录，防止部署时删除自托管模型 (b01305e)
- fix(wake): 修复情绪页设置误显不支持 + 模型加载自动重试 + 状态文案 (e7e35fc)
- fix(ux): 换人按钮提亮+设置面板去冗余+成就徽章对比度修复 (a9ae736)
- fix(voice): 语音唤醒防堆积——即时反馈+状态锁+首轮过滤 (689d6dd)
- fix(ci): 移除 @Testcontainers/@Container 注解，改用 static initializer（修复 CI null 容器报错） (0f87157)
- fix(ci): 修复集成测试连续失败 (e8adc65)
- fix(deploy): 修复后端变更检测管道 bug（grep -q 静默导致 DEPLOY_BACKEND 永不触发） (e1ea1b1)
- fix(tts): 优化语音播放体验 + 修复重播气泡无文字 (4f2b8e6)
- fix(tts): 修复对话进入后语音不自动播放 - TTS 请求添加 JWT Authorization header（修复 401） - 移除 sessionStorage 失败标记持久化（刷新后重试后端） - 清理无用的 sessionStorage 写入 (1819247)
- fix: 设置面板可滚动+麦克风AudioWorklet降级ScriptProcessor (79cba70)
- fix: tts-service Dockerfile改为离线wheels安装（服务器网络慢） (52fc8e8)
- fix: tts-service Dockerfile升级pip解决依赖解析冲突 (64a1f01)
- fix: EmotionSelect测试补充getUser mock (3a98ebf)
- fix: Dockerfile移除已废弃的counseling-tenant模块引用 (13c2f78)
- fix(auth): 注册原子性 + 家庭码展示 (8458a6a)
- fix(auth): 试用注册 age<14 自动写入 guardian_consent，解除对话门禁 (a1dc31f)
- fix(auth): 共享邀请码不再绑定单个用户，防止 DEMO2026 被锁死 (a7f4fb3)
- fix(student): getUser() 返回 unknown 需 as any 断言 (c1ecf8f)
- fix(student): SettingsPanel familyCode 类型注解修复 TS2345 (7c112b2)
- fix(student): 注册流程法律声明后返回注册页 + 设置页展示家庭码 (f8b06c7)
- fix: 审计报告全量修复（15项 P0-P2） (f02a0fb)
- fix: EmotionSelect显示会话创建错误提示 + deploy.sh移除冗余同步步骤 (89750e2)
- fix(ci): skip IT in CI (Testcontainers Docker network unstable on GitHub Actions) (d7f394c)
- fix(ci): student-h5 hooks lint + Testcontainers startup timeout + HikariCP retry (7643b48)
- fix(ci): resolve 3 CI failures - upgrade Spring Boot 3.5.12 + pgjdbc 42.7.12 (Trivy HIGH), fix teacher-web hooks lint, pre-pull Testcontainers images (2a1f907)
- fix(security): SecurityConfig anyRequest().permitAll() → authenticated()（等保收紧） (701a3a0)
- fix(ci): fix-10 CI 修真（Q-01/Q-03 覆盖率门禁+Trivy阻断+IT执行） (d340a75)
- fix(audit): fix-02~09 审计修复批次（世界B删除+安全接线+CI/部署加固） (c9af478)
- fix(deploy): voice-service 依赖源改阿里云镜像 + 修正 compose 环境变量命名 (fb5e242)
- fix(uat): UAT缺陷修复10项——RED回复固化热线/霸凌家暴关键词扩充/时长内存兜底/伙伴音色区分/放松练习语音引导/PIN抖动/14岁以下家长手机号/情绪码值中文化(前后端)/桌面通知页内降级/CORS补PATCH (86eaa17)
- fix: 延长 DEMO2026 邀请码有效期至 2027 年底（V26 迁移） (7097682)
- fix(ci): Trivy 改用 table 输出，移除 SARIF 上传（避免权限问题） (7a3bf37)
- fix(ci): trivy-action 版本标签修正 0.28.0→v0.36.0 (f179dc3)
- fix: TTS 语音合成部署 + 语音唤醒 UX 修复 (9743392)
- fix(api): 解决 PlatformController 与 AdminTenantController 路由冲突（/tenants → /tenant-stats） (f279026)
- fix(db): V24 添加 CREATE EXTENSION vector（生产 pgvector 支持） (7901c17)
- fix(db): V23 索引全面修正 — 移除不存在的 messages 表 + 列名对齐生产库 (6fa5ead)
- fix(db): V23 索引列名修正 status → session_status（counseling_sessions 表实际列名） (6dde391)
- fix(ci): OWASP timeout 从 job 级移至 step 级 (9f52b24)
- fix(security): 生产安全加固 — actuator/swagger 访问控制 + CSP + 种子用户禁用 + 加密 fail-fast (15976ef)
- fix(ci/cd): 修复前端构建路径 + Docker Buildx driver (d9e7958)
- fix(student-h5): Pad 端两个使用故障修复 (1b355d2)
- fix(config): merge duplicate mindsafe YAML key causing context load failure (4ec1a07)
- fix(domain): 将 JsonbTypeHandler 移出 type-handlers-package 扫描路径 (a71ed94)
- fix(domain): 修复 JSONB 列类型不匹配导致摘要/画像/审计持久化失败 (4dbc486)
- fix(e2e): 冒烟脚本防 curl 失败提前退出，段4 改为 AI 回复完成断言 (a7d4134)
- fix(db): V17 纠正 DEMO2026 邀请码租户归属至试用租户 (48b13de)
- fix(ci): 修复集成测试上下文加载与测试库扩展缺失 (abb1934)
- fix(student-h5): 修复生产对话功能（发送按钮 + SSE 流式回复） (ea0abe4)
- fix(student-h5): TTS句间间隔优化 - 短句合并消除句间停顿 (9d4f995)
- fix(voice): 语音识别链路修复 - webm/opus经ffmpeg转WAV(soundfile兼容) + ASR特殊token清理 + DeepSeek模型名deepseek-chat改v4-flash (6a6871f)
- fix(student-h5): TTS自动播放与语音输入修复 + voice-service OOM修复 (8dc7fd8)
- fix(infra): PG 宿主机端口 5432→5433 避免与本地已有 PostgreSQL 冲突 (f8309be)

### 性能

- perf: C1 N+1 批量收口（混合检索/记忆相关性/长期记忆） (6874138)
- perf: LLM重试+主备降级+TTS流式透传+Micrometer监控埋点 (44a923e)
- perf: 麦克风预热策略优化 - 首次触摸后预热代替挂载即预热 (a6a2422)
- perf: 唤醒词响应速度优化 - 缩短窗口/增大重叠/降低静音阈值 (8144101)
- perf(voiceprint): 登录页预加载声纹模型——点击声纹登录时直接就绪 (4f74ede)
- perf(wake): 情绪选择页预加载唤醒模型——进对话时直接就绪 (ef169e0)
- perf(wake): 预加载唤醒模型——利用TTS播放时间窗口提前下载 (d5d02bb)
- perf(model): 模型自托管——从同源服务器加载，告别每次重新下载 (b717018)
- perf(tts): CosyVoice 改用 DashScope SDK WebSocket 流式合成 (adf7143)
- perf(ci): OWASP 扫描全面优化 (e50aa58)
- perf(ci): OWASP NVD 漏洞库缓存 + API key 支持 (59b3d30)

### 其他

- config: 声纹模式切换为remote（验证服务端比对流程） (0320d84)
- fix-12: 孤儿组件裁决——删除3个YAGNI组件+登记36个待接线 (0423701)

### 工程维护

- chore(tts): 切换TTS模型为cosyvoice-v3.5-flash（v3-flash额度即将耗尽） (379535a)
- chore: 冻结远期设计文档（34-50）移入 design/frozen/，首校签约前不实施 (8370108)
- chore(voice): 移除voice-service容器内存硬限制 (7987e05)
- chore: tts-service离线wheels入库+refresh-wheels.sh刷新脚本 (3f963a9)
- chore: .qoder/repowiki 纳入 git 管理（移除 .gitignore 排除项） (3be25ed)
- chore(gitignore): reports/*.md 人工报告白名单（机器产物仍拦截） (51ba9e2)
- chore(deploy): 部署脚本适配 mindsafe 专用用户 (0e426d2)
- chore(student-h5): 源泉圆体子集化脚本(GB2312常用字->woff2) + public/fonts 目录 (d501d35)
- chore(student-h5): Vite HTTPS可配置开关(VITE_HTTPS) + 公网隧道域名白名单(allowedHosts) (15e8425)
- chore: 确认开发决策 + 制定项目开发规范 (82f8d34)
- chore: 将 Qoder IDE 生成的 repowiki 缓存移出版本控制（本地缓存，IDE 自动重建） (2d6d7e0)
- chore: 初始化仓库，存档其他agent探索产出的原始文档快照 (2a54da0)

### 回滚

- revert(tts): 回退synthesize-stream，统一使用/synthesize端点 (49ba533)
- revert: 回退TTS降级修复（恢复原始阈值3次+无超时） (5a81ac8)

### CI/CD

- ci: 用 Trivy 替换 OWASP dependency-check（扫描耗时 18min→1min） (4c3512e)
- ci: CI 仅触发 main 分支，develop 不启用 (257fb17)
- ci: 启用集成测试与 E2E 冒烟门禁，删除失效的 deploy 工作流 (309909e)
