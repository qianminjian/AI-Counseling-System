# doing/100 终端对话版本 · ESP32-S3 硬件接入方案与 SPEC（toC 家庭版）

> 编号：DOC-129 | 创建：2026-12-15 | 修订：2026-12-15（**范围纠正：本项目终端为 toC 家庭版**——初稿误按 toB 校园终端设计，已整体重写）
> 状态：🚧 服务端发布就绪加固完成（2026-12-20，DOC-133 / TOC-UP-007）；**固件实施中（2026-12-20，DOC-134：HW-001~007/010/011 已完成，ESP-IDF 5.4.5 首次编译通过，待真机 HW-008/009/012）** | 进度：Phase 1b 服务端（V50/TocChildIdentityService/TocDataEraser/DeviceDialogueController/DeviceService 扩展）+ parent-h5 修复 + 固件工程 `firmware/esp32-terminal/` 已落地并通过服务端单测/前端测试与类型检查；2026-12-20 完成 toC 服务端深度审计+12 类问题修复，远程增强模拟器 PASS=64（含 WAV voice/analyze 真实 ASR、多孩选择、续期防重放、隐私删除令牌失效/偏好清理）；**2026-12-20 固件全面实施（doing/101 HW-001~007/010/011）：流式分句 TTS 队列/全角标点/休息态锁/中文字体/中文 UI/deviceCode 页/事件补全/通信健壮性 + 修复 HTTP 响应捕获/任务栈等缺陷；`idf.py build` 通过（app 1,630,736 B，merged-bin 0x710000 B），宿主单测 63 checks；仍待真机 E2E（详见 TASK-TRACKER §三十七/§三十八、doing/101 与 reports/hardware-terminal-implementation-2026-12-20.md）**
> 定位：「终端对话版本」的**单一设计事实源**（开发期）——基于当前代码实态，定义 `LCKFB-SZPI-ESP32-S3-VA`（立创·实战派 ESP32-S3）在 **toC 家庭场景**（波波小伙伴家庭版）下从硬件点亮 → 服务端接入 → 固件开发 → 联调测试 → 发布的完整方案与 SPEC。
> 关联：`doc/NST-HW-02_波波蛋_硬件落地实施方案.md`（硬件采购/组装/引脚）、`design/his/85_波波小伙伴toC家庭版_方案与SPEC.md`（toC 产品/家长端/隐私红线）、`design/his/84_无屏交互终端配置体系_方案与SPEC.md`（配网/绑定/设备域）、`design/frozen/89_toC数据链路依赖跟踪.md`（TOC-004/005 冻结根因 = toC 对话数据链路缺失）、`design/his/74_无屏交互终端多形态产品方案_方案与SPEC.md`、`design/frozen/73_实体机器人硬件适配方案_方案与SPEC.md` §九（固件 C 类归口/HMAC）、`design/09`（对话引擎与安全）、`design/04`（部署）。
> 说明：按 `design-document-management` 规则，已冻结/归档文档不修改；与本文冲突处以本文为准（实施完成后合并回主文档再归档）。

> **2026-12-19 更新**：硬件终端实施已暂缓并转入 `design/doing/101_硬件终端_ESP32-S3_后续实施待办与执行手册.md`（HW-001~013 待办与执行手册）；toC 服务端全流程已完善并部署远程 UAT 验证；toC 对话定位升级（儿童陪伴聊天助手 / 成长观察评估 / 分级预警）见 `design/doing/102_toC儿童陪伴聊天助手_升级方案与SPEC.md`（DOC-131）。
>
> **2026-12-20 更新（DOC-134）**：项目负责人指令「全面实施 doing/100」，硬件终端待办已启动实施——HW-001~007/010/011 完成（详见 `firmware/esp32-terminal/README.md`、`design/doing/101` 与 `reports/hardware-terminal-implementation-2026-12-20.md`）；ESP-IDF v5.4.5 首次 `idf.py build` 通过（app 1,630,736 B / 4MB factory 61% 余量；merged-binary 0x710000 B；0 工程 warning），宿主单测 63 checks、设备码脚本测试 8/8 通过；**本机无硬件串口设备，HW-008/009/012 真机验证与 E2E-01~13 尚未执行**；设计正文与验收标准不变（AC-TD-01~12 / E2E-01~13 继续作为真机门禁）。
> **2026-12-27 更新（TOC-UP-038 / DOC-174）**：`report/online` 首次注册信任边界已实施服务端最小加固——首次注册/回连要求 `deviceCode == DeviceCodeUtil.generate(sn)`、SN 长度≤32、已存在设备 `sn` 与登记一致，拦截仅凭公开 deviceCode 的抢先注册/串码；现有固件预置与模拟器默认派生满足兼容。硬件级配对证明/出厂密钥、固件 AI 标识/显式 mode UI 与真机 HW-008/009/012/E2E 仍按负责人要求留待硬件批次统一处理（板卡未到位）。

---

## 一、范围与边界

### 1.1 目标

家长（家庭账号）购买/持有 **立创·实战派 ESP32-S3** 终端，绑定到「波波小伙伴 toC 家庭版」；孩子通过触摸屏/按键发起语音对话，设备完成「录音 → ASR 文字 → 现有对话引擎（CBT/风险识别/安全）→ TTS 语音播报 + 字幕显示」，并可被家长端远程管理（音量/音色/对话偏好，已有 toC 偏好接口）。

**本次同时补上 `frozen/89` 指出的根因链路**：toC 对话数据归属模型（toC 无 tenant、孩子档案不是 users 账号），使 TOC-004（成长报告）/TOC-005（家长风险推送）的解冻前置就绪（是否同步解冻实施由 D-08 决定）。

### 1.2 范围边界

**做（P0 终端对话版本 · toC）：**
- toC 家庭场景：家长手机号注册/登录（已有 TOC-001）→ 创建孩子档案（已有 TOC-002）→ 绑定家庭设备（已有 TOC-003/FAMILY 绑定）→ 远程偏好（已有 TOC-006）
- 服务端：建立 **toC 对话数据归属模型**（虚拟平台租户 + 孩子影子用户，见 §3.2）+ 孩子监护人同意记录 + 设备→孩子身份会话接口 + 设备凭证续期 + 隐私删除扩展到对话数据 + 修复 toC 绑定/音色偏好既有缺口
- 对话引擎/语音链路复用：`/api/v1/voice/analyze`、`/api/v1/chat/sessions*`（SSE）、`/api/v1/tts/synthesize`、`/api/v1/sessions/{id}/close` 零核心改造
- 固件：先刷官方小智固件（`lichuang-dev`）验证硬件；自研轻量 ESP-IDF 固件（REST+SSE；触屏/按键说话；孩子选择 + 字幕 + 播报）
- 测试：服务端单测/集成/契约快照 + 设备模拟脚本 + 真机 E2E + toB 零回归
- 发布：服务端 + 固件试点交付

**不做（P0 之外，YAGNI / 既有冻结归口）：**
- ❌ **toB 校园终端链路**：教师端绑定/租户字段/设备声纹录入任务（CFG-006）/服务端声纹向量提取——初稿误入；toC 家庭「个人专属」场景不需要教师与学校租户
- ❌ **toC 声纹登录**：孩子档案不是 users 账号，且现有服务端声纹 1:N 按 tenant 比对会跨家庭匹配；P0 用「设备屏幕选孩子 / 单孩自动」替代，P1 可做家庭维度声纹（新表/新隔离键）
- ❌ TOC-004 成长报告 / TOC-005 家长风险推送：仍冻结；P0 风险事件落库为后续解冻铺路（D-08 决定是否顺带）
- ❌ 小智协议兼容服务端（WebSocket+Opus+OTA）；唤醒词「你好波波」/全双工打断；SoftAP 配网门户；OTA 下发；摄像头/IMU/灯光/震动
- ❌ 修改 `design/frozen/73`、`design/his/74`、`design/his/84`、`design/his/85` 等既有文档

### 1.3 成功标准（P0 验收总览）

1. 家长 toC 账号创建孩子档案、绑定家庭设备、设置偏好；设备拉到孩子列表与偏好
2. 孩子（触屏选择/单孩自动）开始对话：按住说话 → 10 秒内开始播报 AI 首句语音 + 屏幕字幕；连续 20 轮不崩溃
3. 完整复用安全链路：监护人同意门禁、风险识别（RED/ORANGE 与 S0 静默）、AUTH-030 使用时长的休息引导
4. 家长隐私控制生效：删除数据/删除档案时，toC 对话数据（会话/摘要/风险/画像/同意/影子用户）同步清除；**家长端不暴露原始对话**（隐私红线）
5. 原始音频不落库（转写即删）；日志无学生对话原文/PII；家庭间数据不可互访（同一虚拟租户内按孩子 userId 隔离）
6. 设备 token 过期可自愈；全量回归通过 + 新增单测/契约快照通过后发布

---

## 二、现状盘点（以代码实态为准）

### 2.1 硬件事实（LCKFB-SZPI-ESP32-S3-VA）

> 来源：立创商城商品页（C41430228 / item 43285221）、官方 wiki、`78/xiaozhi-esp32` `main/boards/lckfb/szpi-esp32s3/config.h` 与 `lichuang_dev_board.cc`、`doc/NST-HW-02`。

| 类别 | 规格 |
|------|------|
| 主控模组 | ESP32-S3-WROOM-1-N16R8（双核 LX7 240MHz，**16MB Flash + 8MB Octal PSRAM**） |
| 显示 | 2.0" IPS 320×240 ST7789（SPI3：MOSI=GPIO40，SCLK=GPIO41，DC=GPIO39，无 CS/RST，背光=GPIO42 低有效，SPI mode 2，80MHz） |
| 触摸 | 电容触摸 FT6336/FT5x06（与音频共用 I2C：SDA=GPIO1，SCL=GPIO2） |
| 音频输入 | 双模拟麦 + ES7210 四通道 ADC（含硬件 AEC 参考输入；I2C 地址 0x41 7bit） |
| 音频输出 | ES8311 Codec + NS4150B 功放（PCA9557 IO 扩展 0x19 bit1 使能 PA）+ 板载 1W 喇叭 |
| I2S 引脚 | MCLK=38，WS=13，BCLK=14，DIN=12，DOUT=45（参考采样率 24000；对话录音建议 16000） |
| IO 扩展 | PCA9557（0x19）：bit0=LCD 初始化、bit1=功放 PA_EN、bit2=摄像头电源；初始化 `WriteReg(0x01,0x03); WriteReg(0x03,0xf8)` |
| 姿态/摄像头 | QMI8658 六轴 IMU；GC0308 摄像头（P0 不用） |
| 存储/扩展 | TF 卡槽；2×GH1.25-5P 扩展口（I2C；多功能口 GPIO10/GPIO11 + 3.3V/5V/GND） |
| 按键/LED | 复位键 + 用户键（BOOT=GPIO0）；板载 LED GPIO48 |
| 无线 | WiFi 2.4GHz（802.11 b/g/n）+ BLE 5 |
| 接口/供电 | Type-C（CH340K USB 串口 + CH334F Hub），5V/2A 适配器；无电池管理 |
| 尺寸 | 约 69×41×14mm；商品含白色 3D 打印外壳 + 2 条 GH1.25-5P 杜邦线 |
| 官方固件支持 | `xiaozhi-esp32` 原生支持（BOARD_TYPE=`lichuang-dev`，目录 `boards/lckfb/szpi-esp32s3`），Releases 有 `*_lckfb-lichuang-dev.zip` |

**结论**：板载全套语音交互硬件（双麦/Codec/功放/喇叭/屏/触摸），可跑 16k WAV 录音 + MP3 播放 + LVGL 界面；无电池，桌面/插电家庭形态（`NST-HW-02` 波波蛋外壳）。

### 2.2 toC 已有实现（代码实态）

| 能力 | 代码/表 | 现状 |
|------|---------|------|
| toC 账号 | `TocAuthController` + `TocAuthService` + V42 `toc_family_accounts` | ✅ 手机号验证码注册/登录；JWT `userType=toc_parent`、**tenantId=null**（平台级）；验证码 dev/test 回显、prod 走 SMS=logging（frozen/61） |
| 孩子档案 | `TocProfileController` + `TocFamilyService` + V42 `toc_child_profiles` | ✅ 一账号多孩 CRUD（profile_id/nickname/age/gender/interests），按 family_account_id 隔离；**不是 users 记录** |
| 家庭设备绑定 | `TocDeviceController` + `TocDeviceService` + V39 `device_bindings` | ✅ `bind_type=FAMILY`、`bind_target_id=familyAccountId`、`student_id=profileId`（可选）；parent-h5 绑定流程走 `tocBindDevice`（**当前未传 profileId**） |
| 设备远程偏好 | `TocPreferenceController` + `DevicePreferenceService` + V43 `device_preferences` | ✅ `volume/voicePersona/dialoguePref` 按 family_account_id 隔离；设备 `config/pull` 已下发 `preferences` |
| 隐私控制 | `TocPrivacyController` + `TocPrivacyService` | ✅ 概览 + 不可逆删除（解绑设备/删档案/账号 DISABLED）；⚠️ **未覆盖对话数据**（当前无 toC 对话数据） |
| 设备注册/心跳/配置 | `DeviceController` + `DeviceService` + `DeviceSecurityService` + V44 | ✅ `report/online`（首次返回 `deviceToken`+`deviceSecret`，24h token）、`heartbeat`（30s/90s 离线）、`status`、`config/pull`（已绑定需 `X-Device-Token`，返回 `preferences`） |
| 设备凭证签发 | `DeviceSecurityService` | ✅ HMAC 请求签名校验就绪（`MINDSAFE_DEVICE_SIGNATURE_MODE=OFF|LOG|ENFORCE`，默认 OFF）；**token 过期无续期** |
| 家长端 H5 | `frontend/parent-h5` `toc-login/toc-profiles/toc-devices/toc-privacy/pages/device` | ✅ 登录/档案/设备/偏好/隐私页面；⚠️ 见 §2.3 G-7/G-9 |

### 2.3 服务端缺口（toC 终端对话所需，按代码核实）

| # | 缺口 | 现状证据 | 影响 |
|---|------|---------|------|
| G-1 | **无 toC 对话数据归属模型** | `ConversationService` 全程 `tenantId + studentUserId`：`counseling_sessions.tenant_id NOT NULL`、`student_user_id REFERENCES users(user_id)`、`risk_events/student_profiles/message_summaries` 同构；`MindSafeTenantLineHandler` 无租户上下文即 fail-fast；`GuardianConsentGate` 要求 `consent_records(TenantContext, userId)` | toC 家庭（tenantId=null）无法调用现有对话引擎；这正是 `frozen/89` 记录的「TOC-004/005 冻结根因」 |
| G-2 | **孩子档案无用户身份** | `toc_child_profiles` 仅平台级档案，没有对应 `users` 行；`ConversationService` 创建会话读取 `userMapper.selectById(studentUserId)`（昵称/性别/年级） | 对话引擎无法加载孩子画像/性别/年级，FK 也不允许建会话 |
| G-3 | **设备→孩子身份令牌缺失** | 设备只有 `X-Device-Token`；toC token 仅家长登录态（`ROLE_TOC_PARENT`）；无「设备换取孩子会话身份」接口；parent-h5 绑定未传 profileId | 设备不知道当前是哪个孩子，无法以孩子身份调对话接口 |
| G-4 | **toC 监护人同意缺失** | toC 全链路无 `consent_records` 写入（grep 无 consent）；`GuardianConsentGate` 对 `createSession/sendMessageStream/sendNudgeStream` 强制检查 | 即使打通租户，创建会话也会被 403/20003 拒绝 |
| G-5 | **设备凭证过期无法自愈** | `reportOnline` 已存在设备强制 `validateToken`（24h TTL 且每次轮换 secret），无续期接口 | 设备断电/离线 >24h 永久失联，需家长解绑重绑或人工改库 |
| G-6 | **隐私删除未覆盖对话数据** | `TocPrivacyService.deleteAllData` 当前只解绑设备 + 删档案 + 禁用账号；`TocFamilyService.deleteProfile` 仅删档案行 | 接入对话后若不扩展，会残留会话/摘要/风险/画像/同意/影子用户数据，违反 TOC-007/toC-AC-7 与隐私红线 |
| G-7 | **toC 偏好字段不齐** | parent-h5 音色选项 `qingyu`/`xiaobobo` 不在后端 `VoicePersonaResolver.VALID_PERSONAS`（`xiaoxing/bobo/yueliang/xiaotaiyang/dashu/doudou/qiqiu`）→ 服务端回落画像冷启动，家长所选音色不生效；`dialoguePref` 后端未消费 | 远程管理「音色」对设备无效 |
| G-8 | **toC 风险通知链路冻结** | 对话风险落库走 `RiskEventWriter.write(event, true)` → `NotificationService.notifyRiskEvent` 查同租户活跃教师，toC 无教师 → warn 跳过并 `markSent`；家长风险推送属 TOC-005（frozen/89） | P0 只能落库风险事件；**不能宣称家长会实时收到预警**（见 D-08） |
| G-9 | **toC 绑定验证码呈现断裂** | parent-h5 绑定页调用 `createBindCode` 后丢弃返回的 `code`，页面却提示「设备将语音播报 6 位验证码」；设备端没有获取明文的接口（库中仅存哈希） | 当前 toC 绑定流程实际无法拿到验证码；P0 需修（前端展示/自动带入） |
| G-10 | **toC 声纹能力不适用** | `voiceprint_embeddings` 按 `tenant_id + user_id` 存储并 1:N 比对；孩子无 users/无租户；若共用 TOC 租户做 1:N 会跨家庭匹配 | P0 不做声纹登录（屏幕选孩子），P1 如需声纹必须新增家庭维度存储/过滤 |

### 2.4 既有设计文档与代码/硬件现实的偏差

1. **frozen/73 §4.2「方案 A 复用 H5（树莓派/Android 盒子跑浏览器 kiosk），后端零改造」**：ESP32-S3 不能跑浏览器/H5；本板归入 his/74 + his/84 + NST-HW-02 的固件路线。frozen/73 仅 §九「固件 C 类归口」（HMAC/CFG-009/TOC-006）有效。
2. **his/74 §8.1/§8.2「后端零改造」与 NST-HW-02「小智固件改服务器地址即可接自有后端」**：后端没有 `/api/chat/voice`，现有对话/语音/TTS 接口均要求 JWT+TenantContext，且不兼容小智 OTA+WebSocket+Opus 协议；「零改造」不成立，但缺口已收敛为 toC 身份/同意/续期/删除 4 类（S/G-1~G-6），核心对话引擎仍零改造复用。
3. **his/85 §8.1「toC 平台级表（无 tenant_id）隔离键=family_account_id」**：纯平台级表（toc_accounts/profiles/preferences）保持不变；但 **toC 对话数据必须落租户隔离表**才能复用对话引擎——本文采用「虚拟平台租户 TOC + 影子孩子用户（profileId=userId）」适配模型，隔离不变量与边界见 §3.2。
4. **his/85 TOC-004/005 状态**：冻结原因「toC 对话数据链路未实施」在本次 P0 解决后具备解冻条件；是否本次一起交付由 D-08 决定。

---

## 三、架构决策

### 3.1 通信协议路线比较

| 方案 | 说明 | 优点 | 缺点 | 推荐 |
|------|------|------|------|------|
| **A. 设备 REST + SSE（P0 采用）** | 固件调用现有 HTTP/SSE API（`/voice/analyze`、`/chat/sessions*`、`/tts/synthesize`），服务端补 toC 身份/续期/删除 | 复用对话/安全/风险/使用时长全部引擎；服务端改动小；ESP32 用 `esp_http_client` 可实现；parent-h5 已有偏好下发 | 轮次制（录完才发）、无流式双向音频/打断；单轮延迟 ~2-4s；需固件 SSE 解析 + 分句 TTS | ✅ **P0 推荐** |
| B. 服务端实现小智协议兼容（OTA+WS+Opus） | 固件零改动沿用 xiaozhi-esp32 | 固件能力完整（AEC/唤醒/MCP） | 服务端新增协议栈（版本漂移/Opus 转码/会话事件映射/测试面大），违反 KISS | 暂不采用（P1 若时延/打断有强需求再评估） |
| C. 旁路部署 xiaozhi-esp32-server 桥接 | 第三方 Python 服务转换协议再调本项目 API | 固件零改动 | 新增服务 + 账号/数据合规边界 + 双维护 | ❌ 不推荐（YAGNI/合规） |

**P0 结论**：方案 A——按住说话（push-to-talk）→ 松开上传 → `voice/analyze` 返回文字+情绪 → SSE 流式回复 → 分句 TTS 播放 + 字幕。P1 再评估唤醒词/打断/WS。

### 3.2 toC 对话数据归属模型（核心决策）

**方案比较：**

| 方案 | 做法 | 优点 | 缺点 | 结论 |
|------|------|------|------|------|
| **A. 虚拟平台租户 + 孩子影子用户（推荐）** | 新增保留租户 `TOC`（`public.tenants` 固定 UUID、status=active）；每个孩子档案创建一条同 `profile_id` 的 `users` 影子记录（tenant_id=TOC、user_type=student、昵称/性别/年龄→年级），并写监护人同意记录；设备换取 `tenantId=TOC, userId=profileId` 的短期 access token | **完整复用** ConversationService（CBT/风险/安全/摘要/记忆/使用时长/CTX-Agent）；改动集中在新适配层 + 删除/同步；不新增会话表 | 所有 toC 家庭共用一个 tenant_id：隔离依赖 `student_user_id=profileId`（引擎所有会话/历史操作已按 tenant+userId 双重校验）；平台管理端可看到 TOC 租户需标注；声纹 1:N 不可用于该租户（P0 不用）；影子用户需与档案同步/清除 | ✅ **P0 推荐** |
| B. 扩展现有会话/风险/画像表支持 family/child 归属列并改造引擎 | `counseling_sessions` 等加 `family_account_id/child_profile_id`、tenant 可空、拦截器/服务适配 | 数据模型语义最直接 | 波及对话引擎全链路（787 行 + 依赖链 + 多租户拦截器不变量）、风险高、工期长 | 不推荐（P1 若 toC 规模大再评估） |
| C. 独立 toC 对话表 + 新 TocConversationService | 新建 toc 会话/摘要/风险表，重写编排 | 隔离天然按家庭 | 重复实现安全/风险/编排/记忆等核心逻辑（DRY 违背），易漏安全特性 | ❌ 不推荐 |

**方案 A 不变量（必须测试守住）：**
1. 进入 toC 对话令牌时：`tenantId = TOC_TENANT_ID`（固定常量）、`userId = profileId`、`userType = student`；`TenantContextHolder` 自动绑定 TOC，租户拦截器对租户表自动注入 `tenant_id=TOC`。
2. 所有会话/消息/风险/画像读写同时按 `tenant_id` + `student_user_id(profileId)` 过滤（引擎现有 `isSessionOwner`、`findOwned`、`findHistory` 已是双重条件）。
3. 家庭账号状态/孩子档案归属在签发令牌前校验（`toc_family_accounts.status=ACTIVE`、`child_profile.family_account_id=绑定家庭`）；账号禁用或档案删除后不再签发。
4. 平台级表（toc_*/device_*）不参与租户拦截（现有 `IGNORE_TABLES`），设备侧解析家庭/孩子仍按 `family_account_id` 显式隔离。
5. 禁止在 TOC 租户使用 1:N 声纹 verify（跨家庭匹配）；P1 声纹需独立家庭维度表或查询加 family 过滤。
6. `TOC_TENANT_ID` 常量单点定义（如 `TocTenant.TENANT_ID`）并与迁移种子 UUID 一致；`EntitlementFilter` 因租户 active 解析为 STANDARD（含 `ai_chat/tts/voice_input`）。

### 3.3 身份与触发策略

- **设备身份**：`X-Device-Token`（`DVC_` token，24h；`report/renew` HMAC 自愈续期，P0 不要求所有请求签名）。
- **孩子身份（P0 无声纹）**：设备 `config/pull` 获取该家庭的孩子列表 `children:[{profileId,nickname}]`（FAMILY 绑定）；单孩自动选中；多孩由孩子在设备触摸屏点选昵称；调用 `POST /api/v1/device/dialogue/session`（设备 token + `{deviceCode, profileId?}`）换取短期学生 access token（2h、仅 access、不返回 refresh token；设备只存 RAM）。
- **绑定**：沿用 parent-h5 家庭绑定（FAMILY）——修复 G-9（parent-h5 展示/带入验证码）；绑定 `student_id` 可选（有则作为默认孩子）。
- **家长偏好**：沿用 `config/pull.preferences`（volume/voicePersona/dialoguePref）；修复 G-7 音色选项对齐；`dialoguePref` P0 仅透传/固件展示，不改造对话引擎（P1）。
- **监护人同意**：家长手机号登录的 toC 账号在创建孩子档案（或首次设备会话）时为孩子写入 `consent_records`（tenant=TOC, user_id=profileId, type=guardian_consent, version=`toc-v1.0`）+ 审计；`GuardianConsentGate` 正常放行（D-04 决定是否增加显式同意勾选页）。

### 3.4 固件路线

- **阶段 0（点亮验证）**：USB-C 刷官方 `xiaozhi-esp32` 预编译固件（`lichuang-dev`），验证屏幕/触摸/麦克风/喇叭/WiFi/配网。⚠️ 连接小智官方云，只能用非隐私测试语料，**不得作生产方案**。
- **阶段 1（P0 固件）**：自研轻量 ESP-IDF 工程（`firmware/esp32-terminal/`，新增目录前先更新 `STRUCTURE.md`）：**板级初始化复用立创官方例程 BSP**（`esp32_s3_szp.c/.h` ← `12-speech_recognition`，MIT 镜像；含 LCD/LVGL8/触摸/ES8311+ES7210/SPIFFS）+ 官方 `format_wav.h` + 官方 `11-mp3_player` 同款 `esp-audio-player` 播放；通信按方案 A；触屏/BOOT 键说话；LVGL 基础状态页 + 孩子选择页；应用 `config/pull` 的 volume/voicePersona。
- **阶段 2（P1）**：SoftAP 配网门户（`BoBo_Setup_XXXX`，对齐 his/84 §3.4）、HMAC 全量签名→LOG→ENFORCE、唤醒词/全双工打断、设备音效/灯光/震动（NST-HW-02 外壳）、toC 声纹登录（家庭维度）、OTA。

### 3.5 端到端时序（toC）

```
【首次配置】
家长 toC 手机号登录（TOC-001）
  → 创建孩子档案（TOC-002；服务端同步影子 users + 监护人同意记录）
  → （设备已刷固件、配网联网：reportOnline 注册 + 心跳）
  → parent-h5 扫码绑定设备（TOC-003：bind-code → 页面展示验证码 → tocBind 绑定 FAMILY）
  → 家长设偏好（音量/音色，TOC-006）
  → 设备 config/pull：拿到 preferences + children 列表

【日常使用】
设备待机 → 显示孩子昵称（单孩自动进入；多孩点选）
  → POST /api/v1/device/dialogue/session（设备 token + profileId）
  → 返回该孩子 accessToken（tenant=TOC, userId=profileId, 2h）
  → 孩子按住说话 → 松开 → POST /api/v1/voice/analyze（Bearer）→ text + emotion
  → POST /api/v1/chat/sessions {emotionTag, channel:"device"}（首次/超时后）
  → POST /api/v1/chat/sessions/{id}/messages SSE → 字幕 + 分句
  → POST /api/v1/tts/synthesize（Bearer，persona=偏好音色缺省→画像冷启动）→ MP3 播放
  → 空闲 2 分钟 → close 会话 + 清 accessToken 回待机
【家长端】偏好下发（已有）；隐私删除（扩展后清除对话数据）；TOC-004/005 另议
```

---

## 四、服务端设计 SPEC（toC）

### 4.1 数据与迁移 V50（红线 #3，需项目负责人审批）

`backend/counseling-app/src/main/resources/db/migration/V50__toc_platform_tenant.sql`（+ `db/rollback/V50__toc_platform_tenant.rollback.sql`，E-4 规则）：

```sql
-- 固定 UUID 保留租户：toC 家庭版对话数据归属（所有 toC 家庭共用；隔离靠 student_user_id=profileId）
INSERT INTO public.tenants (tenant_id, tenant_code, tenant_name, status)
VALUES ('90000000-0000-0000-0000-0000000000c0', 'TOC', 'toC 家庭版（平台级）', 'active')
ON CONFLICT (tenant_code) DO NOTHING;
```

- **不新增字段/表**：不改 `device_bindings`（FAMILY 绑定已含 familyAccountId/可选 profileId）；影子用户 `user_id = profile_id`（无需映射列）；同意记录复用现有 `consent_records`（tenant_id=TOC、user_id=profileId）。
- 回滚：`DELETE FROM public.tenants WHERE tenant_code='TOC' AND NOT EXISTS (SELECT 1 FROM tenant_template.users WHERE tenant_id='90000000-0000-0000-0000-0000000000c0');`（有数据时拒绝删除，由应用层先清理）。
- 说明：`TOC` 租户出现在平台管理端租户列表/聚合中——P0 接受并标注（运维可见）；若需隐藏/过滤归 P1。
- 迁移后 `tenantPlanResolver(TOC)` → `active` → `STANDARD`（含 `FEAT_AI_CHAT/FEAT_TTS/FEAT_VOICE_INPUT`），`EntitlementFilter` 对 chat/voice/tts 放行（需集成测试验证）。

### 4.2 影子用户 + 监护人同意同步（`TocChildIdentityService` 新增）

| 时机 | 行为 |
|------|------|
| 创建孩子档案 `TocFamilyService.createProfile` | 同事务（`TenantContextHolder.callAsSystem` + 显式 tenantId=TOC）：①插入 `toc_child_profiles`；②插入 `users(user_id=profileId, tenant_id=TOC, user_type='student', pseudonym=nickname, gender=映射, grade_code=年龄→年级, status='active')`（password_hash/pin_hash 为 null，不可密码/PIN 登录）；③插入 `consent_records(user_id=profileId, tenant_id=TOC, consent_type='guardian_consent', consent_version='toc-v1.0')`；④审计 `TOC_CONSENT_RECORDED` |
| 更新孩子档案 `TocFamilyService.updateProfile` | 同步影子 users 的 `pseudonym/gender/grade_code` |
| 删除孩子档案 `TocFamilyService.deleteProfile` | 调用数据擦除器（§4.5）清除该 profile 的 toC 对话数据 + 影子用户 + 同意记录 + 档案 |
| 隐私删除全部 `TocPrivacyService.deleteAllData` | 遍历所有孩子档案逐一擦除（含影子用户/同意/对话数据）；保留现有解绑设备 + 账号 DISABLED + 审计 |
| 历史存量档案（V50 前创建） | 在 `TocChildIdentityService.ensureForProfile(profile)`（设备 session 接口/更新档案时调用）惰性补建影子用户 + 同意记录（幂等） |

**映射规则**：
- 性别：`MALE→male`、`FEMALE→female`、`UNSPECIFIED/null→null`（`User.gender` 与 `VoicePersonaResolver`/提示词对齐）。
- 年级：`age` 6→1、7→2 … 12→6（`grade = clamp(age-5, 1, 6)`）；age 为空/越界 → `"4"`（`ConversationUtils.parseGradeCode` 默认值），写入 `grade_code` 字符串。
- 安全：影子用户 `password_hash`/`pin_hash` 保持 NULL；`family_code` NULL；避免被 `/pin-login` 等入口选中（登录按 pseudonym+pin，无 pin 不可登录）。所有 `users` 写入在系统作用域 + 显式 tenant_id=TOC；测试需覆盖租户拦截器不误伤、回滚一致性。

### 4.3 新增/修改端点

| 端点 | 方法 | 鉴权 | 说明 | 优先级 |
|------|------|------|------|--------|
| `/api/v1/device/dialogue/session` | POST JSON `{deviceCode, profileId?}` | `X-Device-Token` | **设备换取孩子会话身份**：校验设备 token → ACTIVE FAMILY 绑定 → 家庭账号 ACTIVE → 确定孩子（profileId 属于该家庭；未传则 `binding.student_id`；再不行且家庭仅 1 孩则取之，否则 400「请先在设备上选择孩子」）→ `ensureForProfile`（影子用户+同意，幂等）→ 签发 JWT（userId=profileId, userType=student, tenantId=TOC, 仅 access，2h）→ 审计 `TOC_DEVICE_LOGIN` → 返回 `{userId, displayName, accessToken, expiresInSeconds, profile}`。家庭账号禁用 → FORBIDDEN；无档案 → 400；跨家庭 profileId → FORBIDDEN | P0 新增 |
| `/api/v1/device/report/renew` | POST JSON `{deviceCode, sn?}` + HMAC 头 | `deviceSecret` 签名（`X-Device-Timestamp/Nonce/Signature`） | 设备凭证续期：复用 `DeviceSecurityService.verifyRequestSignature`（±5min/常量时间 + Redis 10min nonce 一次性防重放），通过则 `issueCredentials` 轮换 `deviceToken/deviceSecret` 返回；解决 token 24h 过期失联 | P0 新增 |
| `/api/v1/device/config/pull` | POST | 现有 | **响应扩展**：仅当设备 `ONLINE_BOUND` 且存在 ACTIVE FAMILY 绑定时下发 `children:[{profileId, nickname}]`（来自 `TocFamilyService.listProfiles(familyAccountId)`；不含 age/gender；空则 `[]`）与 `defaultProfileId`（binding.student_id）；`preferences` 按 `deviceCode + 绑定家庭` 双条件读取（**2026-12-20 发布就绪加固**：解绑/隐私删除后不再返回残留偏好） | P0 修改 |
| 现有 `/api/v1/voice/analyze`、`/api/v1/chat/sessions*`、`/api/v1/tts/synthesize`、`/api/v1/sessions/{id}/close`、`/api/v1/tts/personas` | — | 学生 accessToken（toC 签发）+ 现有 | 设备直接调用，**核心零改动** | 复用 |
| 现有 `TocAuth/TocProfile/TocDevice/TocPreference/TocPrivacy` | — | `ROLE_TOC_PARENT` | 保持现状 + 扩展擦除/音色对齐/绑定码显示修复（§4.5/§4.6） | 修改 |
| `POST /api/v1/voice/embedding`（原稿计划） | — | — | **toC P0 不需要**（无声纹登录）；删除出 P0 范围，P1 做家庭维度声纹时再评估 | — |

**`/api/v1/device/dialogue/session` 响应示例：**
```json
{ "code": 0, "message": "success", "data": {
    "userId": "<profileId>", "displayName": "小明",
    "accessToken": "<jaeger access token>", "expiresInSeconds": 7200,
    "profile": { "profileId": "<profileId>", "nickname": "小明" }
  }, "timestamp": "..." }
```
- 路由/安全：新路径加入 `RouteCatalog.PUBLIC_PATTERNS`（设备 token 在 controller/service 内校验，与 report 通道同型）；`rateLimitAction` 新增 `device_dialogue_session`（IP 300/min 既有公开配额 + 可选每设备 10/min）；`RouteCatalogTest` / OpenAPI 契约快照同步。
- 设备 token 续期说明（固件策略）：正常每 8h 用当前 token 调 `reportOnline` 续期（未过期即可）；若因断电 >24h 导致过期，用 `report/renew` + HMAC（需 SNTP 校时）恢复。

### 4.4 对话链路复用契约（固件调用）

| 步骤 | 端点 | 请求 | 关键响应 |
|------|------|------|----------|
| 注册/续期 | `POST /api/v1/device/report/online` | JSON `{deviceCode, sn, firmwareVersion, serverUrl}`；已存在设备带 `X-Device-Token` | `data:{deviceToken, deviceSecret, tokenExpiresAt, status, registered}` |
| 心跳 | `POST /api/v1/device/report/heartbeat` | JSON `{deviceCode}`；30s 一次，90s 离线 | `code=0` |
| 状态上报 | `POST /api/v1/device/report/status` | JSON `{deviceCode, firmwareVersion}` | `code=0` |
| 配置/孩子/偏好 | `POST /api/v1/device/config/pull` | JSON `{deviceCode}` +（已绑定必须）`X-Device-Token` | `{serverUrl, heartbeatIntervalSeconds:30, preferences?, children?, defaultProfileId?}` |
| 孩子会话令牌 | `POST /api/v1/device/dialogue/session` | JSON `{deviceCode, profileId?}` + `X-Device-Token` | `{userId, displayName, accessToken, expiresInSeconds, profile}` |
| 语音分析 | `POST /api/v1/voice/analyze` | multipart `file`（≤10MB，audio/*）+ `Authorization: Bearer <accessToken>` | `data:{text, emotion:{label,labelEn,confidence,scores}, durationSeconds, isNegative, emotionRiskLevel}` |
| 建会话 | `POST /api/v1/chat/sessions` | JSON `{emotionTag, channel:"device"}` + Bearer | `data:{sessionId, greeting, createdAt}` |
| 发消息 | `POST /api/v1/chat/sessions/{sessionId}/messages` | JSON `{content, voiceEmotion?, voiceEmotionConfidence?, inputMode:"voice", ttsMuted:false}` + Bearer；`Accept: text/event-stream` | SSE `data:{"type":"token"|"emotion"|"risk"|"usage_limit"|"usage_warning"|"done"|"error", ...}` |
| TTS | `POST /api/v1/tts/synthesize` | JSON `{text, emotion, persona?, speed?}` + Bearer | 200 `audio/mpeg`；204=合法静默（S0 风险/空）；≤500 字/次 |
| 结束会话 | `POST /api/v1/sessions/{id}/close` | JSON `{}` 或 `{rating?, comment?}` + Bearer | `code=0` |
| 公开提示音 | `POST /api/v1/tts/login-prompt` | 白名单文案（enroll 3 句等） | 200 audio（用于声纹引导，与 toC 无关但保留） |

> 固件必须解析 `ApiResponse.code`（0=成功）；`20003=CONSENT_REQUIRED`、`429=RATE_LIMITED`、`401` 需重新 session/续期。

### 4.5 隐私删除扩展（TocDataEraser）

新增 `TocDataEraser`（服务层，系统作用域 + 显式 `tenant_id=TOC_TENANT_ID AND student_user_id/user_id = profileId`）：
- 删除顺序（满足 FK）：`message_summaries` → `counseling_sessions` → `risk_events` → `risk_notify_outbox`/notifications（按事件/收件人，如存在）→ `student_profiles` → `long_term_memories` → `consent_records` → `emotion_diaries` / `relaxation_*` / `voiceprint_embeddings`（如存在）→ `users`（影子用户）。
- 调用点：`TocFamilyService.deleteProfile`（删除单孩全部数据）、`TocPrivacyService.deleteAllData`（遍历所有孩子后删除）、`TocProfileController.delete`（经 service 自动生效）。
- 验证：单元/集成测试断言所有表行数为 0；保留审计 `TOC_DATA_DELETE`（tenant=null 既有模式）；同时确认设备 session 接口在账号禁用/档案删除后拒绝签发。
- 隐私红线：家长端**不新增任何原始对话查看接口/页面**；TOC-004 成长报告只读摘要/算法提炼数据（若 D-08 解冻则另设计）。

**2026-12-20 发布就绪加固补充（TOC-UP-007）**：
- 擦除范围扩展：除上述 DB 表（含 `quality_scores`/`model_call_logs` 按 sessionId）外，同步清理 Redis 中该孩子的 `chat:memory:{TOC}:{sessionId}`、`session:state:{TOC}:{sessionId}`（含旧格式/暖场计数）、`usage:time`/`usage:warned`（当日/前日）、`toc:guardian-alert:{profileId}:{severity}` 去重键；Redis 异常仅告警不阻断 DB 擦除。
- 凭证即时失效：`JwtAuthenticationFilter` 经 `TocAccountGuard` 校验——`toc_parent` 账号须 ACTIVE 且仅允许访问 `/api/v1/toc/**`、`/api/v1/auth/**`；TOC 租户 student token 须影子用户仍存在/ACTIVE/student；`/api/v1/auth/refresh` 对 DISABLED `toc_parent` 拒绝刷新（修复旧 refreshToken 绕过禁用态）。
- 设备偏好：解绑（`TocDeviceService.unbind`）与隐私删除（`TocPrivacyService.deleteAllData`）清理 `device_preferences`；`config/pull` 偏好仅按当前 ACTIVE FAMILY 绑定家庭双条件下发（修复解绑/删除后匿名或下一家庭拉取旧偏好）。
- 设备签名：`DeviceSecurityService.verifyRequestSignature` 增加 Redis nonce 10min 一次性消费（`device:nonce:{deviceCode}:{nonce}`，fail-open 仅告警）；`report/renew` 续期轮换 secret 叠加防重放。
- 入参边界：`TocFamilyService` 校验昵称≤50 / 年龄 1-18 / 性别枚举 / 兴趣≤500；`DevicePreferenceService` 校验音色≤32 / 对话偏好≤64；`TocDeviceController.bind` 类型化请求体；TOC 控制器空请求体 400；`GlobalExceptionHandler` 406 不再落 500；`TocAuthService` 手机号格式校验 + 验证码 5 次失败锁定 + 并发重复注册转 400。

### 4.6 既有缺口修复（小改动，P0 一并处理）

1. **G-7 音色偏好对齐**：parent-h5 `VOICE_OPTIONS = ['qingyu','xiaobobo']` 改为后端合法值（建议 `xiaoxing`、`bobo` 等，与 `VoicePersonaResolver.VALID_PERSONAS` 单源；或后端加 alias 映射并写测试）；`dialoguePref` P0 仅透传（文档标注引擎未消费）。
2. **G-9 绑定验证码**：parent-h5 `pages/device/index.tsx` step 2 的 `createBindCode` 改为展示 `result.code` 并自动带入/一键填入（不再依赖不存在的「设备语音播报」）；或后端新增设备展示通道（P1）。加前端测试 `tocFlow.e2e`/组件测试同步。
3. **G-8 风险事件语义**：P0 保持现有 `RiskEventWriter.write(event, true)` 行为（无教师 → warn 跳过并 markSent），在文档/代码注释标注「toC 无家长推送通道（TOC-005 冻结）」；风险事件在 `risk_events`（tenant=TOC）可查，供未来 TOC-005 消费。**不虚报家长已收到预警**。
4. **toC 平台租户观测**：在 `DESIGN`/`04` 标注 TOC 租户行；若后台租户列表显示该租户，P0 接受（P1 可过滤）。

### 4.7 风险与使用时长事件处理（对齐 H5 行为）

- `risk` 事件：`metadata.riskLevel` 整数（H5 riskLevel≥2 锁定拥抱安抚姿态；`content` 是给系统/老师的内部处置指令，**不得展示给孩子**）。设备 P0：riskLevel≥2 切「拥抱/安抚」表情并压低音量；RED/S0 由后端 TTS 返回 204 静默（设备不播报）；风险事件由现有管线落库（toC 无教师通知/家长推送）。
- `usage_limit`：展示休息引导页（`content` 文案）、停止录音与输入、可 TTS 播报文案；`usage_warning` 显示一次提示。AUTH-030 每日 30 分钟默认限制在 TOC 租户+孩子 profileId 维度通过 Redis 生效（家长自定义使用时间 P1）。
- `CONSENT_REQUIRED (20003)`：设备显示「请先让家长同意/检查孩子档案」；P0 正常路径因 §4.2 已写同意记录不会触发，作为兜底提示。
- `emotionTag` 映射（设备无开场情绪选择页）：`/voice/analyze` 返回 `emotion.labelEn` → `{happy→happy, sad→sad, angry→angry, fearful/scared→scared, surprised/nervous→nervous}`，`neutral/unknown/other→nervous`（保守）。

---

## 五、固件端设计 SPEC（ESP-IDF）

### 5.1 板级引脚与硬件初始化要点

> 以 `78/xiaozhi-esp32` 的 `boards/lckfb/szpi-esp32s3/config.h` / `lichuang_dev_board.cc` 为准（MIT 可参考）；引脚在 `board_pins.h` 单点定义。

| 功能 | 引脚/地址 |
|------|-----------|
| I2C（音频/触摸/IMU/PCA9557 共用） | SDA=GPIO1，SCL=GPIO2，400kHz |
| I2S 音频 | MCLK=38，WS=13，BCLK=14，DIN（麦克风入 ESP）=12，DOUT（ES8311 播放）=45 |
| ES8311 / ES7210 / PCA9557 / 触摸 | ES8311=0x18（7bit），ES7210=0x41（7bit，8bit 0x82），PCA9557=0x19，FT5x06 标准地址 |
| PCA9557 关键位 | bit0：LCD 初始化写 0；bit1：功放 PA_EN（EnableOutput 置 1）；bit2：摄像头电源（P0 不用）；初始化写 `0x01=0x03, 0x03=0xf8` |
| 屏幕 SPI3 | MOSI=40，SCLK=41，DC=39，CS/RST=NC，背光=42（低有效），320×240 ST7789，`swap_xy=true` `mirror_x=true`，SPI mode 2，80MHz |
| 按键/LED | BOOT 用户键=GPIO0（按下低）；板载 LED=GPIO48 |
| 扩展口 | GPIO10（PWM/LEDC）/GPIO11（WS2812 RMT）→ 震动/灯环（NST-HW-02 §3.4；P0 可选） |
| 摄像头 | GC0308（PCLK=7，VSYNC=3，HREF=46，XCLK=5，数据 D0-D7=16,18,8,17,15,6,4,9；与音频共用 I2C；P0 不用） |
| 采样率 | ES7210/ES8311 初始 24kHz（xiaozhi）；录音建议 16kHz mono |

**要点**：先初始化 PCA9557 再初始化屏/功放；功放不使能完全无声；屏幕镜像/交换照抄 config.h；ES7210 双麦 AEC 参考可参考 xiaozhi `box_audio_codec` 或 ESP-IDF `esp_codec_dev`。

**代码复用（2026-12-15 更新；2026-12-19 与官方网盘 IDF5.4 例程包逐文件复核）**：板级驱动不再自研，直接复用 **立创实战派 ESP32-S3 官方例程**（官方 wiki「开源软件」`01-例程`；官方网盘 `立创实战派ESP32-S3-例程-IDF5.4.zip`；GitHub MIT 镜像 `maker-community/lcsc-shizhanpi-esp32s3-examples`）：
- `firmware/esp32-terminal/main/esp32_s3_szp.c/.h` ← 官方 `12-speech_recognition`（与官方 IDF5.4 包内容完全一致，仅 LF/CRLF；IDF5.4 版含新 I2C master 驱动；I2C/PCA9557/ST7789+LVGL 8+FT5x06/ES8311+ES7210 含 `bsp_get_feed_data` 录音/SPIFFS/QMI8658）
- `main/format_wav.h` ← 官方 `04-audio_es7210`（与官方 IDF5.4 包一致；Espressif CC0/Unlicense）
- MP3 播放复用官方 `11-mp3_player` 同款 `chmorgan/esp-audio-player ~1.0.7` 配置模式（`board.c` 仅挂回调 + 写 `/spiffs/tts.mp3` 后 `audio_player_play(FILE*)`）
- 依赖版本对齐官方例程（官方 IDF5.4 包 `dependencies.lock`，IDF 5.4.3）：LVGL `~8.3.0`（8.3.11）/ esp_lvgl_port `~1.4.0`（1.4.0）/ esp_lcd_touch_ft5x06 `~1.0.7`（1.0.7）/ esp_codec_dev `~1.3.0`（1.3.6）/ esp-audio-player `~1.0.7`（1.0.7）
- 许可：官方例程包未附 BSP 许可证文件；MIT 依据来自社区镜像版权声明（`THIRD_PARTY_LICENSE_maker_community.txt`），`format_wav.h` 文件头 SPDX Unlicense OR CC0-1.0
- 本项目仅自研应用层：`main.c`（设备生命周期/对话状态机）、`device_client.c`（REST/SSE 协议）、`sse_parser.c`、`board.c`（应用 UI 适配/录音播放封装）、`wav.c`（官方 WAV 头封装）；版权声明见 `firmware/esp32-terminal/THIRD_PARTY_NOTICES.md`

### 5.2 固件总体架构（ESP-IDF 5.4+，C/C++）

```
app_main
 ├─ nvs_flash_init + wifi_init_sta（WiFi 凭证 NVS）
 ├─ board_init（I2C、PCA9557、ST7789+LVGL、FT5x06、ES8311/ES7210、按键/LED）
 ├─ device_link_task
 │    ├─ 开机 reportOnline（首次免 token）→ NVS 存 deviceToken/deviceSecret
 │    ├─ 每 8h reportOnline 续期；token 过期则 report/renew（HMAC + SNTP）
 │    ├─ 每 30s heartbeat + config/pull（preferences.volume/voicePersona；children 列表）
 │    └─ family 绑定成功 → 触发「孩子选择/进入待机」
 ├─ dialogue_task（状态机）
 │    ├─ 选择孩子 → POST /device/dialogue/session → 存 accessToken（RAM）
 │    ├─ 按住说话（触屏按钮 / BOOT）→ 录音 WAV（PSRAM）→ 松开
 │    ├─ POST /voice/analyze → text + emotion
 │    ├─ POST /chat/sessions（首次/超时后）→ POST messages SSE → 分句
 │    └─ POST /tts/synthesize 每句 → MP3 解码播放 + 屏幕字幕
 └─ ui_task（LVGL：待机/孩子选择/录音/识别/说话/休息/风险/错误）
```

- 任务间队列通信；LVGL 不阻塞（`lvgl_port` 锁 / `lv_async_call`）；所有 `init` 查 `ESP_ERROR_CHECK`；录音/TTS 缓冲放 PSRAM；原始音频不落盘不写日志。
- 资源预算：8MB PSRAM 充裕（录音 ≤12s≈384KB，TTS 单句 ≤512KB，LVGL+字体+图片 ~1-2MB）；16MB Flash：nvs + factory(4MB) + assets(≈2MB 字体/图片)。

### 5.3 交互状态机（P0 按键/触屏说话，toC）

```
BOOT → 配网/连接 → 注册/心跳 → config/pull
  ├─ 未绑定家庭 → 屏幕显示「请在家长端绑定设备」+ 设备码/二维码（等待 bind）
  ├─ 已绑定 & children=1 → 自动选定孩子 → POST dialogue/session → IDLE
  ├─ 已绑定 & children>1 → 孩子选择页（昵称大按钮）→ 点击后 session → IDLE
  └─ 无孩子档案 → 屏幕提示「请家长先创建孩子档案」

IDLE（待机：波波表情 +「按住说话」大按钮 + 当前孩子昵称）
  ├─ 按住（触屏或 BOOT）→ LISTENING（波形/倒计时，最长 12s）→ 松开
  │    → RECOGNIZING：/voice/analyze（若 accessToken 过期/换人先 session 重新换取）
  │    → THINKING：建会话（无）/发消息 SSE → token 到达即显示字幕并分句
  │    → SPEAKING：TTS 播放（可按触屏「跳过」中断）
  │    → done 且播放队列空 → IDLE（会话保持至空闲超时）
  ├─ 空闲 2 分钟 → POST /sessions/{id}/close + 清 accessToken → 回孩子选择/待机
  └─ 收到 usage_limit → REST（休息引导页，禁输入直到次日/重启）
任意态：riskLevel≥2 → HUG 表情（不展示内部 content）；网络/401/错误 → ERROR 提示可重试
```

- **P0 无声纹**：多孩通过触屏点选昵称；单孩自动进入；换人 = 回孩子选择/空闲超时重选。
- **偏好**：`preferences.volume` 映射 ES8311 音量；`preferences.voicePersona`（修复后为合法值）在 TTS 请求中作为 `persona` 传入；缺省则由服务端画像冷启动。
- **打断**：播放期间按说话键 → 停解码/清队列 → LISTENING（P0 简单打断，不做 AEC 回声消除）。

### 5.4 音频链路参数（P0）

| 环节 | 参数 | 说明 |
|------|------|------|
| 录音 | 16kHz / mono / 16-bit PCM，≤12s（≈384KB，PSRAM） | ES7210 I2S；WAV 头 44 字节；上传 `audio.wav` + `audio/wav` |
| 上传 | `/voice/analyze`、`/dialogue/session`(JSON) multipart/JSON；≤10MB | 16k×12s×2B≈384KB |
| 回复文本 | SSE 累积 token；按 `。！？!?；;\n` 分句（至少 6 字/句，合并短句） | 与 H5 `useTtsPlayer` 思路一致 |
| TTS | 每句 `POST /tts/synthesize` → MP3；**204=静默**；失败重试 1 次后仅字幕 | `esp_audio_codec`/helix MP3 解码 → I2S ES8311；单句 ≤500 字 |
| 音量 | `preferences.volume`（0-100，缺省 70）→ ES8311 增益/软件缩放 | 滑条 P1 |

### 5.5 通信与 JSON/SSE 处理

- `esp_http_client`（超时、`crt_bundle_attach` 支持 HTTPS；内网自签证书 P1 pin/HTTP 过渡）；JSON 用 `cJSON`；multipart 手工拼 boundary；SSE 用 `esp_http_client_open` + `fetch_headers` + `read` 循环，**处理跨 chunk 半行缓冲**，遇空行结束事件，解析 `data:` 行。
- 统一 `ApiResponse{code,message,data,timestamp}`：**按 `code` 判断成功**，不能只看 HTTP 状态。
- SSE 事件：`token`（追加字幕+分句队列）、`emotion`（表情）、`risk`（`metadata.riskLevel`≥2 锁定 hug，不显示 content）、`usage_limit`（休息页）、`usage_warning`（提示）、`done`（全文/本轮结束）、`error`（提示重试）。
- 超时：连接 10s、读/流空闲 30s、总轮次 120s；JSON 上限 16KB；心跳/配置失败退避重试；401 时：设备 token 过期→`report/renew`；孩子 access 过期→重调 `dialogue/session`。

### 5.6 屏幕 UI（LVGL，320×240）

| 状态 | 内容 |
|------|------|
| 启动/联网 | 波波 Logo +「正在连接网络…」；失败重试/配网提示 |
| 未绑定 | 设备码/尾号 +「请在家长端「我的终端设备」扫码绑定」 |
| 孩子选择 | 昵称大按钮列表（≤4 个/页，触控目标 ≥96px）；单孩跳过自动选 |
| 待机 IDLE | 波波表情 + 当前孩子昵称 +「按住说话」大按钮 + WiFi/在线小图标 |
| 录音 | 波形/麦克风 + 倒计时 |
| 识别/思考 | 「波波正在想…」+ 用户识别文本 |
| 说话 | 波波表情 + 滚动字幕 +「跳过」按钮 |
| 休息 REST | `usage_limit` 引导文案，禁输入 |
| 风险 HUG | 拥抱表情 + 安抚提示（不显示内部 risk content） |
| 错误 | 友好提示 + 重试 |

中文字体需 LVGL 子集字体（常用字库放 assets 分区）；P0 可先串口日志 + 英文/数字占位跑通链路，LVGL 中文字体作为里程碑完成项。

### 5.7 配网与配置（P0/P1 分界）

- **P0 简化**：`idf.py menuconfig` / NVS 预置 WiFi SSID/密码、`serverUrl`、`deviceCode`、`sn`（单台调试/试点）。设备码规则 `DeviceCodeUtil`（11 位 + Luhn 校验），可使用已有生成方法/脚本生成并登记。
- **P0 必需**：首次联网 `report/online` 自动注册（状态 ONLINE_UNBOUND）；家长端绑定后变 ONLINE_BOUND，设备 `config/pull` 401/403 感知后进入孩子选择。
- **P1**：SoftAP 配网 `BoBo_Setup_XXXX` + captive portal `192.168.4.1` + 二维码 `/p/:v/:deviceCode`（his/84 §3.4）。

### 5.8 错误处理、离线降级与资源约束

| 场景 | 固件行为 |
|------|---------|
| WiFi 断开 | 自动重连（退避）+ 屏幕提示；对话禁用；重连后补心跳 |
| 服务器不可达 | 本轮提示稍后再试；后台重试心跳；不崩溃 |
| 设备 token 过期 | 走 `report/renew`（需 SNTP 校时）；失败提示家长重启/重绑 |
| 家庭账号禁用/设备解绑 | `config/pull`/session 返回失败 → 清 accessToken → 回未绑定提示 |
| 无孩子档案 / 多孩未选择 | 屏幕提示家长创建档案 / 进入孩子选择页 |
| 孩子 accessToken 过期（2h） | 重调 `dialogue/session` 换取新 token（无需孩子重新操作） |
| 空识别/录音过短 | 提示「没听清，再说一次吧」 |
| `CONSENT_REQUIRED` | 提示家长确认同意/支持提示 |
| `usage_limit` | REST 页，禁输入，可播报引导语 |
| TTS 204/失败 | 204 静默继续；失败重试 1 次后跳过仅字幕 |
| 内存分配失败 | 释放本轮缓冲回 IDLE + 提示；日志记录（不含孩子原文） |
| 掉电/重启 | NVS 保留 WiFi/设备码/token/secret；启动 reportOnline/续期 |

### 5.9 从 0 开始的新手实施教程

**需要准备**：电脑、USB-C 数据线、5V/2A 适配器；ESP-IDF v5.4+；Python 3.10+；Git；可选 VSCode + Espressif IDF 插件。（采购/组装/3D 打印见 `NST-HW-02` §2/§四/§五。）

**Step 0 · 硬件验证（刷官方固件，30 分钟）**
1. 从 `https://github.com/78/xiaozhi-esp32/releases` 下载 `*_lckfb-lichuang-dev.zip`，解压得到 `merged-binary.bin`。
2. 烧录（二选一）：
   - 浏览器：`https://espressif.github.io/esp-launchpad/` → Connect 选串口 → 选 bin → 地址 `0x0` → Program → Reset；
   - 命令行：`esptool.py --chip esp32s3 erase_flash`（可选）→ `esptool.py --chip esp32s3 write_flash 0x0 merged-binary.bin`。
3. 首次启动配网：手机连 `Xiaozhi-XXXX` 热点 → `http://192.168.4.1` → 选 2.4G WiFi → 配网成功后重启。
4. 验证：屏幕/表情、触摸、唤醒词（默认“你好小智”）、喇叭出声。⚠️ 该步用小智演示服务，**只说测试语料，禁止输入真实儿童隐私**。
5. 记录硬件状态，进入自研固件。

**Step 1 · 安装 ESP-IDF（一次性）**
```bash
mkdir -p ~/esp && cd ~/esp
git clone -b v5.4 --recursive https://github.com/espressif/esp-idf.git
cd esp-idf && ./install.sh esp32s3
. ./export.sh
idf.py --version
```
（Windows 用 Espressif IDE/VSCode 插件按向导安装；国内可设 `IDF_GITHUB_ASSETS` 镜像。）

**Step 2 · 编译烧录固件（P0 工程生成后）**
```bash
cd firmware/esp32-terminal
idf.py set-target esp32s3
idf.py menuconfig        # WiFi/服务器地址/设备码（Kconfig.projbuild）
idf.py build
idf.py -p /dev/tty.usbserial-XXXX flash monitor    # macOS 用 ls /dev/tty.usb* 查串口；Ctrl+] 退出
```
- 板级初始化可参考 `git clone --depth 1 https://github.com/78/xiaozhi-esp32.git` 的 `main/boards/lckfb/szpi-esp32s3/`（MIT 保留声明）。
- **排错清单**：找不到串口→换数据线/装 CH340 驱动/查 `/dev/tty.usb*`；烧录失败→按住 BOOT 点 RESET 进下载模式；白屏/镜像错→检查 swap_xy/mirror_x、背光 GPIO42 低有效、PCA9557 初始化；无声→查 PA_EN(PCA9557 bit1)+ES8311 I2S；麦克风无数据→查 ES7210 0x41、I2S DIN=GPIO12/MCLK/WS/BCLK；首次编译 10–20 分钟正常。

### 5.10 关键代码参考（片段，完整工程在 Phase 2 生成并验证编译）

**(a) `main/board_pins.h`**
```c
#pragma once
#include "driver/gpio.h"
#define PIN_I2C_SDA       GPIO_NUM_1
#define PIN_I2C_SCL       GPIO_NUM_2
#define PIN_I2S_MCLK      GPIO_NUM_38
#define PIN_I2S_WS        GPIO_NUM_13
#define PIN_I2S_BCLK      GPIO_NUM_14
#define PIN_I2S_DIN       GPIO_NUM_12   /* ES7210 mic -> ESP32 */
#define PIN_I2S_DOUT      GPIO_NUM_45   /* ESP32 -> ES8311 */
#define PIN_LCD_MOSI      GPIO_NUM_40
#define PIN_LCD_SCLK      GPIO_NUM_41
#define PIN_LCD_DC        GPIO_NUM_39
#define PIN_LCD_BL        GPIO_NUM_42   /* low active */
#define PIN_BOOT_BUTTON   GPIO_NUM_0
#define PIN_LED           GPIO_NUM_48
#define PCA9557_ADDR      0x19
#define ES8311_ADDR       0x18          /* 7-bit */
#define ES7210_ADDR       0x41          /* 7-bit (8-bit 0x82) */
#define TOUCH_ADDR        0x38          /* FT5x06 standard */
```

**(b) WAV 头（16k/mono/16bit）**
```c
static void wav_write_header(uint8_t *buf, uint32_t pcm_bytes, uint32_t rate) {
    memcpy(buf + 0, "RIFF", 4);
    uint32_t riff = 36 + pcm_bytes; memcpy(buf + 4, &riff, 4);
    memcpy(buf + 8, "WAVEfmt ", 8);
    uint32_t fmt = 16; memcpy(buf + 16, &fmt, 4);
    uint16_t audio_fmt = 1, ch = 1, block = 2;
    uint32_t byte_rate = rate * 2;
    uint32_t sr = rate;
    memcpy(buf + 20, &audio_fmt, 2);
    memcpy(buf + 22, &ch, 2);
    memcpy(buf + 24, &sr, 4);
    memcpy(buf + 28, &byte_rate, 4);
    memcpy(buf + 32, &block, 2);
    uint16_t bits = 16; memcpy(buf + 34, &bits, 2);
    memcpy(buf + 36, "data", 4);
    memcpy(buf + 40, &pcm_bytes, 4);
}
```

**(c) 设备 session 换取孩子身份（JSON）**
```c
/* POST /api/v1/device/dialogue/session
   Header: X-Device-Token: DVC_... ; Body: {"deviceCode":"...","profileId":"..."} */
char body[256];
snprintf(body, sizeof(body),
         "{\"deviceCode\":\"%s\"%s%s%s}",
         device_code,
         profile_id[0] ? ",\"profileId\":\"" : "",
         profile_id[0] ? profile_id : "",
         profile_id[0] ? "\"" : "");
/* 解析 data.accessToken 存入 RAM；解析 data.displayName 显示在屏幕 */
```

**(d) SSE 行解析（跨 chunk 缓冲）**
```c
if (strncmp(line, "data:", 5) == 0) {
    cJSON *ev = cJSON_Parse(line + 5);
    const char *type = cJSON_GetStringValue(cJSON_GetObjectItem(ev, "type"));
    if (!strcmp(type, "token")) { /* 追加字幕 + 分句队列 */ }
    else if (!strcmp(type, "emotion")) { /* 更新表情 */ }
    else if (!strcmp(type, "risk")) { /* metadata.riskLevel>=2 → hug；不显示 content */ }
    else if (!strcmp(type, "usage_limit")) { /* 休息页 */ }
    else if (!strcmp(type, "done")) { /* 本轮结束 */ }
    cJSON_Delete(ev);
}
```

**(e) 状态机枚举**
```c
typedef enum { ST_BOOT, ST_UNBOUND, ST_SELECT_CHILD, ST_IDLE, ST_LISTENING,
               ST_RECOGNIZING, ST_THINKING, ST_SPEAKING, ST_REST, ST_ERROR } app_state_t;
```
> 完整代码（WiFi/NVS/LVGL/ES8311/ES7210/TLS/multipart/SSE/MP3/孩子选择）已在 `firmware/esp32-terminal/` 提交（Phase 2，TD-008）：**板级驱动复用官方例程 BSP**（`esp32_s3_szp.c/.h`、`format_wav.h`）与官方 `esp-audio-player` 播放方案（见 §5.1 代码复用说明与 `THIRD_PARTY_NOTICES.md`）；自研部分仅应用层。**2026-12-20 更新（DOC-134）**：已完成 HW-001~007 代码加固 + 中文字体 `lv_font_chinese_16.c` + `scripts/gen-device-code.py`；ESP-IDF v5.4.5 首次 `idf.py build` 通过（app 1,630,736 B；merged-binary 0x710000 B；0 工程 warning），宿主单测 63 checks；**真机 HW-008/009/012 与 E2E 仍待连接硬件验证**。

---

## 六、软硬件配套（toC 端到端 SOP）

### 6.1 角色与操作矩阵

| 角色 | 操作 | 时机 |
|------|------|------|
| 运维 | 部署服务端（V50 TOC 租户种子 + 后端新接口 + parent-h5 修复）；确认 HTTPS/网络可达 | 上线前 |
| 运维/家长 | 设备刷 P0 固件并预置 WiFi/服务器地址/deviceCode；上电联网 `reportOnline` | 首次 |
| 家长 | toC 手机号注册/登录 → 创建孩子档案（触发影子用户+同意）→「我的终端设备」扫码/输入设备码绑定（验证码 P0 由页面展示/带入）→ 设置音量/音色偏好 | 首次/变更 |
| 孩子 | 设备屏幕选择自己（单孩自动）→ 按住说话 → 听语音/看字幕；离开后空闲自动清身份 | 日常 |
| 家长 | 查看设备在线状态/修改偏好；删除档案或「隐私控制→删除全部数据」（同步擦除对话数据） | 随时 |

### 6.2 首次配置流程（家庭现场 SOP，P0）

1. 服务端部署并验证：`tenants` 出现 TOC 行；`/api/v1/device/dialogue/session`、`/api/v1/device/report/renew` 可用；parent-h5 新版本可展示绑定码。
2. 烧录固件并配置 WiFi/服务器/deviceCode/sn → 上电 → 屏幕显示已联网/等待家长绑定（设备列表状态 ONLINE_UNBOUND）。
3. 家长登录 parent-h5：确保至少 1 个孩子档案；进入「我的终端设备」→ 扫码/输入设备码 → 获取验证码（页面显示/带入）→ 确认绑定 → 设备变 ONLINE_BOUND。
4. 设备 `config/pull` 获取 `children + preferences`：单孩自动进入待机；多孩显示选择页。
5. 设置偏好（音量/音色；修完 G-7 后音色生效）。
6. 孩子按住说话验证对话；家长端「隐私控制」验证删除语义（测试环境）。

### 6.3 故障排查表

| 现象 | 优先排查 |
|------|---------|
| 设备一直离线 | WiFi 2.4G/密码、`serverUrl` 可达、HTTPS 时间、设备 token 是否过期（401 → renew 需 SNTP） |
| 家长端看不到设备 | `reportOnline` 是否成功、deviceCode 是否通过 `DeviceCodeUtil` |
| 绑定失败 | 绑定码是否页面正确带入（G-9）；`bind-code` 是否生成；家庭账号 token 是否有效 |
| 无孩子列表/不能对话 | 家庭是否创建孩子档案；`device_bindings` ACTIVE FAMILY；`config/pull` 是否带 `X-Device-Token`；孩子档案 → 影子用户/同意是否已建（ensure 日志） |
| 对话报 403/20003 | `consent_records` 是否存在（tenant=TOC, user_id=profileId, guardian_consent）；`TenantContext` 是否 tenant=TOC |
| 对话报 403/权益 | TOC 租户行缺失 → `TenantPlanResolver` 判 TRIAL（缺 `voice_input`）；确认 V50 已执行且 tenants.status=active |
| 没声音 | PCA9557 bit1 PA_EN、ES8311 I2S、TTS 是否 204（S0 风险静默）、MP3 解码；查 `/api/v1/tts/status` |
| 音色偏好不生效 | G-7：parent-h5 选项与 `VALID_PERSONAS` 对齐 + 固件 TTS 传 `persona` |
| 风险预警家长没收到 | 预期行为（TOC-005 冻结，G-8）；风险事件已落 `risk_events`（tenant=TOC） |
| 隐私删除后仍有数据 | 检查 `TocDataEraser` 表清单/事务/系统作用域 + 显式 tenant/profile 过滤 |

---

## 七、测试与发布计划

### 7.1 测试分层与资产

| 层 | 范围 | 工具 | 门禁 |
|----|------|------|------|
| 服务端单测 | `TocChildIdentityService`（影子用户/同意/映射/幂等/存量 ensure）、`DeviceDialogueService`（session 校验/跨家庭拒绝/禁用拒绝）、`TocDataEraser`（各表清零）、`DeviceSecurityService` renew、`RouteCatalog`、`TocPreference` 对齐 | JUnit 5/Mockito；`mvn verify` | 全绿 + 覆盖率门禁 |
| 集成/契约 | 设备模拟全链路（报告→绑定→config pull→session→语音→chat→SSE→tts→close）；隐私删除后查库全零；TOC 租户 STANDARD 权益放行；会话隔离（家庭 A 不能读写家庭 B） | `*IT`/MockMvc、OpenAPI 快照（`scripts/gen-openapi-snapshot.sh` / ContractOpenApiIT） | 快照同步 |
| 前端 | parent-h5 绑定码展示 + 音色选项 + 测试更新；toB 零回归 | vitest | 全绿 |
| 真机 E2E | 见 7.3 | 实机 + parent-h5 | P0 发布门禁 |
| 回归 | 后端/前端/Python/shell 全量 CI 12 job | CI | 全绿（TOC-010 toB 零回归） |

### 7.2 验收标准（EARS，P0）

| 编号 | 验收语句 |
|------|---------|
| AC-TD-01 | When 设备首次上电联网, the device shall 调 `report/online` 并每 30s 心跳，家长端设备列表可见在线/固件版本。 |
| AC-TD-02 | When 设备离线超过 24h 导致 device token 过期, the device shall 通过 `report/renew`（HMAC 证明）获得新 token 恢复上报，无需人工重绑。 |
| AC-TD-03 | When 家长创建孩子档案, the system shall 同步创建影子用户（profileId=userId, tenant=TOC）与监护人同意记录；When 档案更新/删除, the system shall 同步更新/连同对话数据清除。 |
| AC-TD-04 | When 家长在 parent-h5 绑定家庭设备, the device shall 在 `config/pull` 获得 `children` 列表与 `preferences`；单孩自动选定，多孩展示选择页。 |
| AC-TD-05 | When 设备调用 `dialogue/session`（设备 token + profileId）, the system shall 校验 FAMILY 绑定/孩子归属/账号状态并签发 2h accessToken；跨家庭 profileId/禁用账号/未绑定均拒绝。 |
| AC-TD-06 | When 孩子按住说话松开, the device shall 上传语音并完成 ASR；命中/建会话后 10 秒内开始播报 AI 首句语音并显示字幕。 |
| AC-TD-07 | When 设备上传语音, the system shall 不落库原始音频（临时文件处理后删除），日志不出现儿童对话原文。 |
| AC-TD-08 | When 后端返回 SSE `risk`, the device shall 不展示内部 `content`，riskLevel≥2 切换安抚表情；S0 风险 TTS 返回 204 静默。 |
| AC-TD-09 | When 后端返回 SSE `usage_limit`, the device shall 展示休息引导页并禁用录音输入。 |
| AC-TD-10 | When 家长执行「删除档案」或「隐私控制→删除全部数据」, the system shall 清除该孩子全部 toC 对话数据（会话/摘要/风险/画像/记忆/同意/影子用户），家长端不提供原始对话查看。 |
| AC-TD-11 | While 设备空闲超过 2 分钟, the device shall 关闭会话并清除内存中的孩子 accessToken 回到孩子选择/待机；换孩子不串会话。 |
| AC-TD-12 | When 连续 20 轮对话与 30 分钟运行, the device shall 无崩溃/看门狗复位/内存持续下降；家庭间会话/历史/风险数据不可互访。 |

### 7.3 联调环境与真机测试矩阵

1. 本地/测试环境：`deploy/docker-compose.yml` 起 PG/Redis/backend/voice-service/tts-service（或 test compose）；创建测试 toC 家庭账号（dev 验证码回显）、孩子档案、生成 deviceCode（`DeviceCodeUtil`）。
2. 先跑设备模拟脚本（Phase 1 产出）：注册→心跳→parent 绑定→config pull→session（单孩/多孩/跨家庭）→语音 fixture→chat SSE→TTS→close→隐私删除验证。查库：`users(tenant=TOC)`、`consent_records`、`counseling_sessions.tenant_id=TOC/student_user_id=profileId/channel='device'`、`risk_events`、删除后各表 0 行。
3. 真机矩阵：

| 用例 | 步骤 | 期望 |
|------|------|------|
| E2E-01 上线 | 上电→联网→reportOnline→心跳 | 家长端在线、固件版本正确 |
| E2E-02 绑定 | parent-h5 绑定（验证码展示/带入） | 绑定成功；设备变 ONLINE_BOUND |
| E2E-03 孩子同步 | 家长创建/重命名/删除孩子 | 设备 config pull 孩子列表同步；session 可选；删除后无法会话且数据清零 |
| E2E-04 单孩/多孩 | 1 孩自动进入；2 孩显示选择页 | 选择后进入待机显示昵称 |
| E2E-05 对话 | 按住说话松开（说一句测试语） | 字幕正确；AI TTS 语音播报；会话落库 channel=device |
| E2E-06 多轮 | 连续 5 轮 | 上下文延续；时延记录 |
| E2E-07 风险 | 测试话术触发风险分级 | `risk_events` 落库（TOC/profile）；设备表情变化；S0 静默；不显示内部文案 |
| E2E-08 使用时长 | 调低每日限额→超限发言 | 休息页出现、输入禁用 |
| E2E-09 断网/恢复 | 断 WiFi 30s 恢复 | 提示、自动重连心跳、不崩溃 |
| E2E-10 token 过期 | 缩短 TTL 测试（设备 token / 孩子 access） | renew / session 自动恢复 |
| E2E-11 隐私删除 | 家长删除档案/全部数据 | 数据库相关表清零；设备下次请求被拒 → 回未绑定/无档案提示 |
| E2E-12 长稳 | 30 分钟/20 轮 | 无崩溃、内存稳定 |
| E2E-13 偏好 | 家长改音量/音色→设备拉取→下一轮 | 音量生效；合法音色 persona 传给 TTS 生效 |

### 7.4 发布步骤与回滚

**服务端发布**（生产环境已下线：先在本地/测试环境验证；复建后走 `deploy.sh`）：
1. 合并前：`mvn verify`（含新测试/ContractOpenApiIT）、voice/tts pytest、parent-h5 vitest、shell tests；更新 `scripts/sql/01_schema.sql`（V50 是数据种子，不改 schema，快照无需变更但按 CI 校验确认）。
2. 备份数据库 → Flyway 自动执行 `V50__toc_platform_tenant.sql`（**红线 #3 需批准**）→ 确认 `tenants` 有 TOC active 行。
3. 部署后端（及 parent-h5 前端修复）；冒烟 `tests/e2e/smoke-test.sh` + toC 设备模拟脚本；确认 toB 回归（既有 chat/teacher/parent 路径不受影响）。
4. 回滚：后端回退上一镜像；V50 回滚脚本仅在无 TOC 用户数据时删除租户行；否则保留（无害）并回退代码。

**固件发布**：
1. 版本号 `firmwareVersion`（如 `td-0.1.0`）随 `report/status` 上报；构建 `merged-binary.bin`。
2. 试点交付：USB-C 刷机（`esptool.py write_flash 0x0 ...`）→ 现场按 §6.2 配置/绑定/验证 → 执行 E2E 清单。
3. 回退：USB 重刷上一版本；P1 再做 OTA。

### 7.5 风险与缓解

| 风险 | 影响 | 缓解 |
|------|------|------|
| 虚拟 TOC 租户共享导致隔离假设被破坏 | 跨家庭数据泄露 | 不变量测试（跨 profile 访问 session/历史/关闭均 404/403）+ 禁止 TOC 1:N 声纹 + 代码评审检查所有新查询带 tenant+userId |
| 影子用户与档案不同步/残留 | 孤儿数据、隐私删除不彻底 | 事务同步 + ensure 幂等 + 擦除器表清单单测 + 集成测试查零行 |
| 监护人同意合规（自动记录是否足够） | PIPL 合规风险 | D-04 决策：最小 P0 与家长登录即同意口径，显式同意 UI 作为可选/后续；审计留痕 |
| 无 toC 家长风险推送（TOC-005 冻结） | 红/橙风险家长不知情（与 toB 有教师通知不同） | 文档/产品明示；D-08 决定是否解绑 TOC-005；P0 至少落库风险事件可在后续消费 |
| 平台管理端出现 TOC 租户/数据 | 运营口径混淆 | 标注租户为「toC 家庭版（平台级）」；P1 过滤/聚合分离 |
| toC 绑定验证码 UI 缺口未修 | 绑定流程不可用 | P0 必带 G-9 修复 + 前端测试 |
| ESP-IDF 环境/硬件首次点亮 | 固件进度风险 | Phase 0 官方固件验证 + xiaozhi 板级参考（MIT）；先串口/英文 UI 再中文字体 |
| 生产环境未复建（已下线） | 无法正式发布 | 先在本地/测试环境交付并验收；复建环境另行决策 |

---

## 八、分阶段实施计划

> 估算为参考工期；**Phase 1 开始前需拍板 §九 + 审批 V50（红线 #3）**。

| 阶段 | 任务 | 主要文件/产出 | 验收 | 预估 |
|------|------|--------------|------|------|
| **Phase 0 硬件点亮** | 刷官方 `lichuang-dev` 固件验证屏/触/麦/喇叭/WiFi；装 ESP-IDF 5.4（用户操作/授权，红线 #5） | 运行记录 | §5.9 Step 0 通过 | 0.5 天 |
| **Phase 1a 设计定稿** | D-01~D-08 拍板；确认 toC 范围/数据模型/同意口径 | 本文定稿 | 决策记录 | 0.5 天 |
| **Phase 1b 服务端（toC）** | V50 TOC 租户种子 + rollback；`TocChildIdentityService`（影子用户/同意/映射/ensure）；`TocFamilyService` CRUD 联动 + `TocDataEraser`（profile/privacy 删除）；`DeviceDialogueController`（session）+ `DeviceService` 扩展（`report/renew`、`config/pull` children）；RouteCatalog/限流/审计/契约快照；G-7/G-9 前端修复；单测+集成+设备模拟脚本 | 后端 + parent-h5 + 测试 + 快照 | §7.2 AC-TD-01/02/03/04/05/10 服务端通过；全量回归绿 | 2–3 天 |
| **Phase 2 固件 MVP** | 新建 `firmware/esp32-terminal/`（先改 `STRUCTURE.md`）：板级初始化（I2C/PCA9557/LVGL/ST7789/FT5x06/ES8311/ES7210）、NVS/WiFi、device_link（online/heartbeat/config/renew）、孩子选择、session、录音 WAV、voice/analyze、chat SSE、分句 TTS + MP3 播放、状态机/UI 基础页、错误处理 | ESP-IDF 工程 + README | 编译通过；真机跑通单轮对话 | 5–8 天 |
| **Phase 3 联调与测试** | 真机 §7.3 全矩阵；时延/内存调优；修复；设备模拟脚本/契约；测试报告 | 报告（reports/）+ 修复提交 | §7.2 全部 AC 通过；无 P0/P1 缺陷 | 2–4 天 |
| **Phase 4 发布（试点）** | 服务端发布；固件版本冻结/刷机；家庭现场 SOP；观察 | 发布记录 + 台账 | 试点家庭稳定运行并完成 E2E | 1–2 天 |
| **P1 候选（不阻塞 P0）** | toC 家庭维度声纹（新隔离表/过滤）；TOC-004 成长报告 / TOC-005 家长风险推送（D-08 可提前）；SoftAP 配网门户；HMAC 全量签名→ENFORCE；唤醒词/全双工/打断；`dialoguePref` 接入 Prompt；家长端自定义使用时长；OTA；LED/震动；TOC 租户平台管理端过滤 | — | 另立 doing 专题/迭代 | 后续 |

**Phase 1b 文件清单（预计）**：
- 新增：`backend/counseling-app/src/main/resources/db/migration/V50__toc_platform_tenant.sql`、`db/rollback/V50__toc_platform_tenant.rollback.sql`；`backend/counseling-service/.../toc/TocChildIdentityService.java`、`TocDataEraser.java`、`backend/counseling-api/.../controller/DeviceDialogueController.java`（或并入 DeviceController）、对应测试。
- 修改：`TocFamilyService.java`（create/update/delete 联动）、`TocPrivacyService.java`（擦除调用）、`TocDeviceService.java`（如绑定默认 profileId 支持/校验）、`DeviceService.java`（`pullConfig` 扩展、`report/renew` 支持）、`DeviceSecurityService.java`（如需实际签发/轮换封装）、`RouteCatalog.java`、`DeviceController.java`、`TocPreferenceController`/parent-h5 `toc-devices`（音色选项）、parent-h5 `pages/device/index.tsx`（绑定码展示）、`frontend/student-h5/src/__contract__/openapi.json` 快照、既有测试同步。

---

## 九、待拍板决策（项目负责人）

| # | 决策 | 选项 | 推荐 | 影响 |
|---|------|------|------|------|
| D-01 | P0 范围：仅 toC 家庭终端对话（不做 toB 校园终端/声纹任务） | A 仅 toC / B 同时做 toB | **A**（用户明确终端是 toC；原稿 toB 方案作废） | 决定范围 |
| D-02 | 设备通信协议：设备 REST+SSE 自研固件 vs 服务端实现小智 WS 协议 | A REST+SSE / B 小智 WS | **A** | 决定服务端与固件工作量 |
| D-03 | toC 对话数据归属模型：虚拟 TOC 租户 + 孩子影子用户 vs 表结构扩展 vs 独立 toC 服务 | A 虚拟租户+影子用户（推荐）/ B 表改造 / C 独立服务 | **A**（最大复用对话/安全引擎；改动集中） | 决定数据模型与工期 |
| D-04 | toC 监护人同意记录：P0 在家长创建孩子档案/首次设备会话时自动写入（家长手机号登录即视为同意并留痕） vs P0 先加显式同意勾选页 | A 自动留痕 / B 显式同意页 | **A**（P0 最小；条款文案/显式 UI 作为后续合规优化） | 影响合规口径与 UI 工期 |
| D-05 | toC 孩子身份方式：P0 屏幕选孩子/单孩自动（无声纹） vs P0 即做声纹登录 | A 屏幕选择（推荐）/ B 声纹 | **A**（音色/多孩可用；声纹需新增家庭维度表防跨家庭匹配，P1） | 影响固件 UI 与工期 |
| D-06 | 是否批准 V50 迁移（向 public.tenants 插入 TOC 保留租户行，**红线 #3**） | 批准 / 调整方案 | **批准**（无租户行会导致 EntitlementFilter 判 TRIAL 缺 voice_input） | 阻塞 Phase 1b |
| D-07 | 固件代码位置与触发方式：本仓库 `firmware/esp32-terminal/`（先更新 STRUCTURE）；P0 按键/触屏说话 | A 本仓 + 按键 / B 独立仓 / C 唤醒词 | **本仓 + 按键说话** | 影响仓库结构与工期 |
| D-08 | TOC-004 成长报告 / TOC-005 家长风险推送：本次是否同步解冻实施 | A 保持冻结（P0 仅对话+风险落库）/ B 同步解冻 | **A**（先交付对话；TOC-005 安全价值高，建议紧随其后单独立项） | 影响范围与工期 |

> 未决风险：ESP-IDF 工具链安装（红线 #5 全局依赖，需你执行或授权）；最大技术风险是固件首次点亮与音频驱动（Phase 0 官方固件验证 + xiaozhi 板级参考缓解）；虚拟租户隔离、同意合规、隐私删除完整性需测试强覆盖。

---

## 十、引用文件

- `design/his/85_波波小伙伴toC家庭版_方案与SPEC.md`（toC 账号/档案/绑定/偏好/隐私/部署）
- `design/frozen/89_toC数据链路依赖跟踪.md`（TOC-004/005 冻结根因 = toC 对话数据链路）
- `design/his/84_无屏交互终端配置体系_方案与SPEC.md`（配网/绑定/设备域）
- `design/his/74_无屏交互终端多形态产品方案_方案与SPEC.md`（交互机制/隐私红线）
- `design/frozen/73_实体机器人硬件适配方案_方案与SPEC.md` §九（固件 C 类归口/HMAC）
- `doc/NST-HW-02_波波蛋_硬件落地实施方案.md`（采购/组装/3D 打印/引脚参考/新手路径）
- 代码：`backend/.../TocAuthController.java`、`TocDeviceController.java`、`TocProfileController.java`、`TocPreferenceController.java`、`TocPrivacyController.java`、`TocDeviceService.java`、`TocFamilyService.java`、`TocPrivacyService.java`、`DeviceController.java`、`DeviceService.java`、`DeviceSecurityService.java`、`ConversationServiceImpl.java`、`GuardianConsentGate.java`、`VoicePersonaResolver.java`、`RiskEventWriter.java`、`NotificationServiceImpl.java`、`EntitlementFilter.java`、`RouteCatalog.java`
- 前端：`frontend/parent-h5/src/pages/toc-login|toc-profiles|toc-devices|toc-privacy|device/index.tsx`、`services/device.ts`
- 硬件资料：立创商城 `https://item.szlcsc.com/43285221.html`；`https://wiki.lckfb.com/zh-hans/szpi-esp32s3/`；`https://github.com/78/xiaozhi-esp32`（`boards/lckfb/szpi-esp32s3/`）
