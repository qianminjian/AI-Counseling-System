# 硬件终端固件实施与首次编译报告（2026-12-20，DOC-134）

> 范围：按项目负责人 2026-12-20 指令「全面实施：`design/doing/100_终端对话版本_ESP32-S3硬件接入方案与SPEC.md`」执行。
> 设计单一事实源：`design/doing/100_终端对话版本_ESP32-S3硬件接入方案与SPEC.md`（DOC-129）；待办台账：`design/doing/101_硬件终端_ESP32-S3_后续实施待办与执行手册.md`（DOC-130）。
> 硬件：LCKFB-SZPI-ESP32-S3-VA（立创·实战派 ESP32-S3，16MB Flash + 8MB PSRAM）。

## 一、结论（先给结果）

- **HW-001~007（固件业务缺口）全部实施完成**，并修复了代码审计新发现的一批会导致固件实际不可用的缺陷（`esp_http_client_perform` 响应体为空、16KB JSON 缓冲压栈、WiFi 重复初始化、`emotionTag` 未映射、会话身份残留、TTS 缓冲不足等）。
- **HW-004 中文字体 + 中文 UI、HW-005 未绑定页 deviceCode、设备码生成脚本均已完成**；宿主单测 63 项、设备码测试 8 项全绿。
- **HW-010 ESP-IDF 已按授权安装（本机 `~/esp/esp-idf`，v5.4.5）**；**HW-011 首次编译通过**：`idf.py build` 成功，工程源码 0 warning；应用镜像 **1,630,736 B（0x18e210，4MB factory 分区剩余 61%）**；已生成 `build/merged-binary.bin`（0x710000 B）。
- **未完成/不能声称完成**：本机当前无 ESP32-S3 串口设备，**未烧录、未上真机**；HW-008（录音通道/位宽/音量）、HW-009（TTS/PA 播放、切回录音）、HW-012（真机 E2E-01~13、首句时延、30 分钟长稳）、HW-013（正式冻结/现场刷机 SOP 执行）仍待连接硬件后验证。当前二进制为「编译验证产物」，不是已通过真机验证的发布版本。

## 二、固件实施清单（doing/101 HW-001~007）

| 编号 | 内容 | 实现/文件 | 验证 |
|------|------|-----------|------|
| HW-001 | SSE 流式分句 TTS 队列 | 新增 `sentence_splitter.c/.h`、`tts_player.c/.h`；`main.c` SSE `token` 回调增量分句 → `tts_player_enqueue` → 独立 TTS/播放任务（16KB 栈）；首句不等整段回复 | 宿主单测；编译通过；流式逻辑代码审查 |
| HW-002 | 分句标点修复 | 句末 `。！？；!?;\n`；`，、` 不切；不足 6 个非空白字符合并下一句；单句 450 字符上限；UTF-8 跨 feed 分片安全 | `test_host.c` 8 组分句用例（含全角标点、合并短句、逐字节分片、上限切分） |
| HW-003 | `usage_limit` 休息态禁用输入 | `main.c` `enter_rest_state`/`rest_should_unlock`/`ST_REST`；触屏/BOOT 按下忽略，`board.c` 隐藏说话按钮；次日（UTC+8，SNTP 可用）或重启解锁；休息引导语可 TTS 播报 | 编译通过；代码审查（待真机 E2E-08） |
| HW-004 | 中文字体 + 中文 UI 文案 | 新增 `lv_font_chinese_16.c`（Noto Sans SC Regular 子集，OFL-1.1，6,897 字符，16px/1bpp，约 0.3MB）；`THIRD_PARTY_LICENSE_NotoSansSC_OFL.txt`、`THIRD_PARTY_NOTICES.md`；`board.c` 全部中文状态页/按钮/错误提示 | 字符覆盖脚本校验（源码非 ASCII 字符全部在字体集内）；编译通过 |
| HW-005 | 未绑定页展示 deviceCode | `ui_show_unbound` 显示「请在家长端「我的终端设备」完成绑定 + 设备码：XXXXXXXXXXX」；已绑定无档案单独提示；多孩选择页（每页 4 个按钮+翻页） | 编译通过；待真机 E2E-02/03/04 |
| HW-006 | SSE 事件补全 | `usage_warning` 提示一次（横幅）；`error` 友好提示重试；`risk` riskLevel≥2 切拥抱状态+压低音量（≤50%）且不展示内部 content；TTS 失败重试 1 次后仅字幕；`emotion` 更新 TTS 情绪 | 编译通过；代码审查（待真机 E2E-07） |
| HW-007 | 通信健壮性 | `device_client.c`：`config/pull` 401 自动 renew 重试；未绑定/解绑清理孩子列表与身份/偏好；心跳失败记录并在 404 时重注册；SSE `open/write/fetch_headers/read` 流读取 + 120s 总超时/30s 空闲超时 + 结尾 flush；HTTP 状态码/API code 透传给状态机 | 编译通过；代码审查；待真机断网/过期场景（E2E-09/10） |

## 三、本次深度审计额外发现并修复的关键缺陷

> 这些不是 HW 列表中的显式条目，但会导致固件即便编译通过也无法完成真实对话，已在同轮修复。

1. **HTTP JSON 响应始终为空（致命）**：原实现使用 `esp_http_client_perform()` 后再 `esp_http_client_read_response()`；ESP-IDF 5.4 源码确认 `perform` 已内部消费响应体并清空缓存，导致所有 JSON 接口解析失败。已改为 `event_handler`（`HTTP_EVENT_ON_DATA`）捕获响应体（JSON 与 TTS 二进制下载均适用）。
2. **任务栈溢出风险（致命）**：原 `device_client.c` 多个函数在栈上声明 16KB `resp` 缓冲 + TLS 握手栈，而主任务栈仅 8192；已改为 PSRAM 分配 16KB 响应缓冲 + 主任务栈 16384 + TTS 任务栈 16384（另将识别文本移出 run_turn 栈；移除未使用的 4KB s_reply；DIRAM 由 184,818 B/54.08% 降至 164,346 B/48.09%，剩余 177,414 B）。
3. **`report/online` 首注册后 `config/pull` 401 不自愈**：已按 HW-007 增加 renew 重试；未绑定响应清理 `children/preferences/accessToken/session`。
4. **孩子会话 `emotionTag` 传了原始 `neutral` 而非映射值**：按 doing/100 §4.7 统一 `protocol_emotion_tag_from_label`（neutral/unknown/other→nervous；fearful→scared），并用于 `dev_create_session`。
5. **`voice/analyze`/`config/pull` 等把 401 折叠为 -1**：状态机无法触发自动 renew/重开 session；现统一返回 HTTP 状态或 API code，主流程按 401/403/429 分别重试或提示。
6. **WiFi 初始化循环重入**：原 `while(!wifi_connect())` 外部循环会重复 `esp_wifi_init/esp_netif_init`；已拆成一次初始化 + EventGroup 等待重连。
7. **设备未绑定/解绑/隐私删除后残留旧孩子身份与旧偏好**：客户端清理家庭态；主状态机回未绑定/无档案页；空闲 2 分钟关闭会话清 accessToken。
8. **SSE 读循环超时/断流处理**：补总超时、空闲超时、半行缓冲结束 flush、abort 中断；播放期间按住说话/点跳过可停止 TTS 并回 Listening（P0 简单打断）。
9. **TTS 单句缓冲容量**：长句 MP3 可能超过原 512KB；提升至 1MB PSRAM（总 PSRAM：WAV 400KB + MP3 1MB + LVGL 显示缓冲）。
10. **配置保护**：启动校验 11 位 Luhn deviceCode；非法时屏幕提示并停止注册，避免设备持续请求返回 400。

## 四、设备码脚本与测试

- `scripts/gen-device-code.py`：与后端 `DeviceCodeUtil` 完全同源算法（10 位 base32 + Luhn mod-32），支持 `--sn` 生成、`--verify` 校验、`--self-test`；已对齐 Java 单测向量：
  - `BB-2026-000123` → `ZC5U6KCFSJN`
  - `BB-2026-000456` → `PJSJA9UYANR`
  - `BOBO-TEST-0001` → `YP8USPR2Q3F`
- `tests/unit/scripts/gen-device-code-test.sh`：8/8 通过（CI shell-tools 自动拾取该命名模式）。
- `firmware/esp32-terminal/tests/run_host_tests.sh`：63 checks 通过（ASan/UBSan；`sentence_splitter`/`protocol_utils`/`sse_parser`/`wav`）。

## 五、环境与构建证据（2026-12-20 本机实录）

- **ESP-IDF**：授权后安装到 `~/esp/esp-idf`（`release/v5.4`，版本文件 **5.4.5**），工具链 `~/.espressif`（xtensa-esp-elf 14.2.0 / riscv32-esp-elf / gdb / openocd / esp-rom-elfs / cmake 3.30.2 / ninja 1.12.1 / Python 3.12 环境）。
  - 说明：本机 GitHub git 协议极慢，ESP-IDF 主仓改用 Gitee 官方镜像 `EspressifSystems/esp-idf` 克隆；23 个子模块按主仓记录的确切 commit 从 GitHub codeload tarball 拉取填充（本机环境处理，不改变仓库内容）。
  - 说明：本机默认 `python3` 为 uv 缓存的 3.13 venv，`export.sh` 需要 PATH 中优先 Python 3.12；构建时使用 `PATH=/tmp/py312bin:$PATH`（指向 `/opt/homebrew/bin/python3.12`）并设置 `IDF_SKIP_CHECK_SUBMODULES=1`（因本地子模块以 tarball 方式填充、无 `.git` 元数据）。标准开发者按官方 `install.sh` 使用 git 子模块无需该处理。
- **依赖组件**（component manager 下载到 `managed_components/`，已 gitignore）：`lvgl/lvgl 8.3.x`、`espressif/esp_lvgl_port 1.4.x`、`espressif/esp_lcd_touch_ft5x06 1.0.7`、`espressif/esp_lcd_touch 1.2.x`、`espressif/esp_codec_dev 1.3.x`、`chmorgan/esp-audio-player 1.0.7`、`chmorgan/esp-libhelix-mp3 1.0.3`。
- **命令**：`idf.py set-target esp32s3`（CMake 配置完成）→ `idf.py build`（2 次，0 工程 warning）→ `idf.py size` → `idf.py merge-bin`。
- **镜像产物（`firmware/esp32-terminal/build/`，已 gitignore）**：
  - `esp32_terminal.bin`：1,630,736 B（`0x18e210`；factory 4MB，剩余 0x271df0 = 61%）
  - `bootloader.bin`：22,400 B（0x5780）
  - `storage.bin`：SPIFFS 3MB 分区镜像（空文件系统，仅 `.gitkeep` 忽略；TTS MP3 运行期写入）
  - `merged-binary.bin`：0x710000 B（bootloader 0x0 + partition 0x8000 + app 0x10000 + storage 0x410000；flash mode dio/80m/16MB）
  - `idf.py size`：Flash Code 1,027,078 B / Flash Data 470,356 B / DIRAM 164,346 B（48.09%）/ Total image 1,630,616 B
- **字体**：`lv_font_chinese_16.c` 2.0MB 源码（生成工具 `lv_font_conv@1.5.2` 本机临时使用，不入仓）；`NotoSansSC-Regular.otf` 来自 `notofonts/noto-cjk`（OFL-1.1，全文入库）。
- **构建警告**：初次编译仅 `main.c` 未用函数 `clear_session_identity` 警告，已删除并重编译至 0 工程 warning。

## 六、未完成项与发布前门禁（诚实台账）

| 项 | 状态 | 说明 / 下一步 |
|----|------|--------------|
| HW-008 录音格式/通道真机验证 | ⏳ 待硬件 | 本机无 ESP32-S3 串口设备；需连接板卡验证 ES7210 MIC1 `raw[3*i]`、16k/位宽/增益后按需调整 `board.c` |
| HW-009 播放链路真机验证 | ⏳ 待硬件 | 验证 `/spiffs/tts.mp3`、PA 时序/无爆音、`bsp_codec_set_fs` 切回录音后 ASR 正常 |
| HW-012 烧录 + 真机 E2E-01~13 | ⏳ 待硬件 | 需要连接板卡 + menuconfig 配置（WiFi 2.4G、`https://yun.gxjugu.com`、deviceCode/SN）后执行 doing/100 §7.3 |
| HW-013 固件冻结/刷机 SOP | 🟡 部分 | `merged-binary.bin` 已可构建；正式冻结需先完成 HW-012 与版本号/镜像 SHA-256 登记 |
| 生产 HTTPS / 证书 | 待配置 | 固件已启用 `esp_crt_bundle_attach`；UAT 使用 `https://yun.gxjugu.com`；需真机校验证书链 |
| 设备首次上报信任边界 | 遗留设计议题 | 服务端 `report/online` 首注册无 token（P0 既有设计）；量产前建议评估 SN↔deviceCode 派生绑定/配对证明增强（不阻塞 P0 联调） |
| P1（不阻塞 P0） | 未做 | SoftAP 配网门户、语音唤醒/全双工/打断、AEC、OTA、LED/震动、家长自定义时长、`dialoguePref` 入 Prompt |

## 七、建议的真机联调步骤

1. 连接板卡，确认 `/dev/cu.usbserial-*` 出现；在仓库根准备测试 WiFi/服务器/设备码/SN。
2. `cd firmware/esp32-terminal && source ~/esp/esp-idf/export.sh && idf.py menuconfig` 填写配置（不要提交 `.env`/密钥/个人 WiFi）→ `idf.py build`。
3. `idf.py -p /dev/cu.usbserial-XXXX erase_flash flash monitor`，观察注册/心跳/config pull/未绑定页展示 deviceCode。
4. 家长端 UAT 绑定设备 → 核实孩子选择/待机/中文 UI/字幕/语音/休息/风险 hug。
5. 按 doing/100 §7.3 执行 E2E-01~13 并记录时延/内存/长稳；完成后把结果回填 `design/doing/101`、`design/TASK-TRACKER` 与 `design/BEACON`，并冻结 `td-0.1.0` 镜像。

## 八、关联文件

- 设计：`design/doing/100_终端对话版本_ESP32-S3硬件接入方案与SPEC.md`、`design/doing/101_硬件终端_ESP32-S3_后续实施待办与执行手册.md`
- 固件：`firmware/esp32-terminal/`（README / THIRD_PARTY_NOTICES / main/* / tests/）
- 脚本：`scripts/gen-device-code.py`、`tests/unit/scripts/gen-device-code-test.sh`
- 台账：`design/BEACON.md`、`design/TASK-TRACKER.md`、`design/DESIGN-OVERVIEW.md`、`README.md`、`CHANGELOG.md`、`STRUCTURE.md`
