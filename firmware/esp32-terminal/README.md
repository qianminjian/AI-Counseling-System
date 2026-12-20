# esp32-terminal — toC 终端对话固件 P0（LCKFB-SZPI-ESP32-S3-VA）

> doing/100（DOC-129）Phase 2 / TD-008；doing/101（DOC-130）HW-001~013。服务端接口契约见 `design/doing/100_终端对话版本_ESP32-S3硬件接入方案与SPEC.md` §4.4。
> **实施状态（2026-12-20，DOC-134）**：HW-001~007（SSE 流式分句 TTS 队列、全角标点/短句合并、`usage_limit` 休息态锁定输入、中文字体+中文 UI、未绑定页 deviceCode、SSE 事件补全、通信健壮性）、HW-010（ESP-IDF 5.4.5 安装）、HW-011（首次编译通过；`idf.py size`/`merge-bin` 产出）已完成；HW-008/HW-009（录音/播放真机验证）与 HW-012（烧录+真机 E2E-01~13）待连接硬件执行；HW-013 合并镜像已可构建，正式冻结/刷机 SOP 见下文。
> 验证证据（本机）：ESP-IDF **v5.4.5** 首次 `idf.py build` 通过（0 工程 warning）；`esp32_terminal.bin` **1,630,736 B**（0x18e210；4MB factory 分区剩余 61%）；`build/merged-binary.bin` **0x710000 B**；宿主单测 **63 checks 通过**；设备码脚本测试 8/8 通过。

## 代码复用说明（不重复造轮子）

| 模块 | 来源 | 说明 |
|------|------|------|
| 板级 BSP：`main/esp32_s3_szp.c/.h` | **立创实战派 ESP32-S3 官方例程**（`12-speech_recognition`；2026-12-19 与官方网盘 `立创实战派ESP32-S3-例程-IDF5.4.zip` 逐字节核对一致，仅 LF/CRLF 差异） | I2C、PCA9557（PA/LCD_CS）、ST7789+LVGL 8+FT5x06 触摸、ES8311/ES7210 音频（`bsp_get_feed_data` 录音）、SPIFFS、QMI8658 |
| WAV 头：`main/format_wav.h` | 官方例程 `04-audio_es7210`（Espressif CC0/Unlicense） | `wav_header_t` / `WAV_HEADER_PCM_DEFAULT`（`wav.c` 薄封装） |
| MP3 播放 | 官方例程 `11-mp3_player` 同款方案 + `chmorgan/esp-audio-player ~1.0.7` | `board.c` 仅做回调配置（`bsp_i2s_write` / `bsp_codec_set_fs` / `bsp_codec_mute_set` + `pa_en`），TTS 存 `/spiffs/tts.mp3` 后 `audio_player_play(FILE*)` |
| 中文显示 | `main/lv_font_chinese_16.c`（Noto Sans SC Regular 子集，OFL-1.1） | LVGL 8 格式 16px/1bpp，6,897 字符（GB2312 汉字 + ASCII + 常用标点 + 固件 UI 文案用字），约 0.3MB 二进制数据；来源/许可见 `THIRD_PARTY_NOTICES.md` 与 `THIRD_PARTY_LICENSE_NotoSansSC_OFL.txt` |
| UI 库 | `lvgl/lvgl ~8.3.0` + `espressif/esp_lvgl_port ~1.4.0` | 版本对齐官方例程 |
| **本项目自研（业务层）** | `main.c`、`device_client.c/.h`、`sse_parser.c/.h`、`sentence_splitter.c/.h`、`protocol_utils.c/.h`、`tts_player.c/.h`、`board.c`（应用 UI 适配/录音/播放封装） | 设备生命周期、状态机、HMAC 续期、孩子选择、REST/SSE 对话、流式分句 TTS 队列、风险/休息态处理、中文界面 |

许可证与版权声明见 `THIRD_PARTY_NOTICES.md` 与 `THIRD_PARTY_LICENSE_maker_community.txt`。

## 功能范围（P0，2026-12-20 加固后）

- WiFi 2.4G 连接（Kconfig 预置；P1 SoftAP 门户）；SNTP 校时（`report/renew` 签名必要）
- 设备生命周期：`report/online`（首次免 token，NVS 持久化 deviceToken/secret）→ 30s 心跳 → `config/pull`（`children` + `preferences.volume/voicePersona`）→ token 过期 `report/renew`（deviceSecret HMAC-SHA256）
- 孩子选择：单孩自动进入；多孩触摸屏选择（每页 4 个昵称按钮，>4 可翻页；`defaultProfileId` 仍由服务端下发但 P0 多孩按 SPEC 显示选择页）
- 会话身份：`POST /api/v1/device/dialogue/session` → 孩子 2h accessToken（RAM；空闲 2 分钟关闭会话并清除身份）
- 对话：按住说话（触屏 / BOOT）→ 16k mono WAV（≤12s，PSRAM）→ `voice/analyze` → `chat/sessions` + `messages` SSE → **token 回调内增量分句入队** → 独立播放任务逐句 `tts/synthesize` → MP3 播放 + 滚动字幕（首句不等整段回复）
- 分句规则：`。！？；!?;\n` 句末切分；`，、` 不切分；不足 6 个非空白字符与下一句合并；单句上限 450 字符（低于 TTS 500 字上限）；支持 UTF-8 跨分片
- 事件处理：`token`（字幕+分句）、`emotion`、`risk`（riskLevel≥2 切拥抱状态并压低音量，不展示内部 content）、`usage_limit`（休息引导页+禁用录制输入直至次日 CST/重启，可播报引导语）、`usage_warning`（横幅提示一次）、`done`、`error`（友好重试提示）
- 交互：播放/思考期间按说话键或触屏「跳过」可中断当前轮（P0 简单打断，无 AEC）；TTS 失败重试 1 次后跳过仅保留字幕
- 屏幕 UI（中文）：启动/联网/注册/同步配置、未绑定（展示 11 位 deviceCode + 家长端绑定指引）、无孩子档案、孩子选择、待机、录音倒计时进度条、识别/思考、说话字幕、休息、拥抱安抚、错误
- 通信健壮性：JSON 响应经 `esp_http_client` 事件回调捕获（修复 `perform` 后读响应为空）；TTS 二进制下载同样走事件回调；`config/pull` 401 自动 renew 重试；心跳失败告警并处理 404 重注册；SSE 总超时 120s、空闲 30s、跨 chunk 半行解析与结尾 flush；未绑定/解绑时清空孩子身份与偏好
- 配置校验：启动校验 Kconfig deviceCode（11 位 Luhn mod-32），非法时屏幕提示且不发起注册

## 构建与烧录

```bash
# 1) 安装 ESP-IDF 5.4（一次性；红线 #5，已获项目负责人 2026-12-20 授权安装 v5.4）
mkdir -p ~/esp && cd ~/esp
git clone -b v5.4 --recursive https://github.com/espressif/esp-idf.git
cd esp-idf && ./install.sh esp32s3
# 本机实际安装路径：~/esp/esp-idf（v5.4.5）+ ~/.espressif（Python 3.12 环境）
# 若默认 python3 非 3.12，export 前把 Python 3.12 加入 PATH

# 2) 配置并编译（WiFi 2.4G / 服务器地址 / deviceCode / SN / firmwareVersion）
cd firmware/esp32-terminal
source ~/esp/esp-idf/export.sh
idf.py set-target esp32s3
idf.py menuconfig      # BoBo Terminal (toC ESP32-S3)
idf.py build
idf.py size            # app 分区 4MB；2026-12-20 实测 1,630,736 B（61% free）
idf.py merge-bin       # 产物 build/merged-binary.bin

# 3) 烧录（连接硬件后）
idf.py -p /dev/cu.usbserial-XXXX flash monitor
# 或仅 USB 合并镜像：python -m esptool --chip esp32s3 erase_flash && \
#   python -m esptool --chip esp32s3 write_flash 0x0 build/merged-binary.bin
```

设备码生成（与后端 `DeviceCodeUtil` 同源规则）：

```bash
python3 scripts/gen-device-code.py --sn BOBO-TEST-0001   # -> YP8USPR2Q3F
python3 scripts/gen-device-code.py --verify YP8USPR2Q3F  # VALID
```

`idf.py menuconfig` 需配置项：

| 配置项 | 说明 | 示例 |
|--------|------|------|
| `TERMINAL_WIFI_SSID` / `TERMINAL_WIFI_PASSWORD` | 家庭 2.4GHz WiFi | 测试环境单独配置，不写入仓库 |
| `TERMINAL_SERVER_URL` | 服务端地址；生产 HTTPS（crt bundle 校验证书） | UAT `https://yun.gxjugu.com` |
| `TERMINAL_DEVICE_CODE` | 11 位设备码（`gen-device-code.py --sn <SN>`） | `YP8USPR2Q3F`（示例 SN `BOBO-TEST-0001`） |
| `TERMINAL_SN` | 出厂 SN（与设备码对应，续期 HMAC 用） | `BOBO-TEST-0001` |
| `TERMINAL_FW_VERSION` | 状态上报固件版本 | `td-0.1.0` |

## 宿主机单测

无需 ESP-IDF/硬件，验证纯 C 模块（`sentence_splitter` / `protocol_utils` / `sse_parser` / `wav`，ASan/UBSan）：

```bash
bash firmware/esp32-terminal/tests/run_host_tests.sh   # 2026-12-20 实测：OK: 63 host checks passed
bash tests/unit/scripts/gen-device-code-test.sh         # 8/8 通过
```

## 首次构建/上机注意

- 本工程已在本机用 ESP-IDF 5.4.5 首次编译通过并生成 `build/merged-binary.bin`；尚未连接真机，因此 **HW-008（录音通道/位宽）、HW-009（播放链路/PA）、HW-012（真机 E2E）仍未验证**，不要将本机编译产物直接作为已通过真机验证的发布版本。
- 板级 BSP 对齐 IDF 5.4 官方案例版本（新 I2C master 驱动 `driver/i2c_master.h` + 触摸/音频 `bus_handle`）；依赖版本锁定在 `dependencies.lock`：LVGL 8.3.11 / esp_lvgl_port 1.4.0 / esp_lcd_touch_ft5x06 1.0.7（+esp_lcd_touch 1.2.1）/ esp_codec_dev 1.3.6 / esp-audio-player 1.0.7 / esp-libhelix-mp3 1.0.3 / IDF 5.4.5（component manager 下载到 `managed_components/`，已 gitignore）。
- 与官方例程 `sdkconfig` 有意差异：`FREERTOS_HZ=1000`、主任务栈 **16384**（承担 TLS/SSE，避免 16KB JSON 缓冲压栈；JSON 响应缓冲改为 PSRAM 16KB 分配，DIRAM 剩 177,414 B/51.9%）、`TLS 证书包 DEFAULT_CMN`；`FLASH_MODE_AUTO_DETECT` 开启时实际生成镜像为 `dio` 80M（更稳），分区 factory 4M + storage 3M。
- 录音：复用 12-speech_recognition 官方 BSP `bsp_get_feed_data(false, ...)`（4→3 通道输出），取 MIC1（`raw[3*i]`）；若实际板卡 mic 通道顺序/增益不同按 HW-008 真机验证调整 `board.c`。
- 播放：TTS MP3 经 SPIFFS `/spiffs/tts.mp3` 交给官方 `esp-audio-player`；`pa_en(1)` 由播放器 PLAYING 回调触发（与 11-mp3_player 一致）；TTS 单句缓冲 1MB PSRAM（长句余量），总 PSRAM 预算：录音 400KB + MP3 1MB + LVGL 显示缓冲（PSRAM）。
- 中文显示：所有 UI 文案与动态字幕使用 `lv_font_chinese_16`（GB2312 + 标点 + UI 用字）；若后续新增非常用字需用 `lv_font_conv` 重新生成字体子集并同步 `THIRD_PARTY_NOTICES.md`。
- 休息态：`usage_limit` 后锁定按键/触屏说话；解锁条件=UTC+8 次日（SNTP 时间可用）或重启；服务端 `usage_limit` 文案同时由 TTS 播报（失败自动跳过）。
- 生产部署请使用 HTTPS（`esp_crt_bundle_attach` 已配置）。
- 设备绑定由 parent-h5「我的终端设备」完成（验证码页面展示/自动带入）。

## 待真机验证（HW-008/009/012/013）

1. 上电串口日志：`Connecting WiFi...` → `wifi connected` → SNTP → `正在注册设备…` → `正在同步配置…` → 未绑定页展示 deviceCode。
2. 家长端（远程 UAT）注册/建孩子档案/绑定 deviceCode → 设备 30s 内进入孩子选择或待机。
3. 真机首测：录音 WAV 保存检查（MIC1 通道/位宽/音量）、TTS 播放/PA 无爆音/切回录音 ASR、首句时延 ≤10s、`esp_get_free_heap_size` 与 PSRAM 水位。
4. 执行 doing/100 §7.3 E2E-01~13（含 30 分钟/20 轮长稳、断网、token 过期、隐私删除、偏好生效），记录结果并回填 doing/101。
5. 发布前冻结版本号 `td-0.1.0`、记录镜像 SHA-256、输出 USB 刷机 SOP/回退方案（P1 OTA）。
