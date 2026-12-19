# esp32-terminal — toC 终端对话固件 P0 MVP（LCKFB-SZPI-ESP32-S3-VA）

> doing/100（DOC-129）Phase 2 / TD-008。服务端接口契约见 `design/doing/100_终端对话版本_ESP32-S3硬件接入方案与SPEC.md` §4.4。
> **实施状态（2026-12-19）**：固件 P0 MVP 代码与官方复用比对已完成；硬件终端后续实施（ESP-IDF 安装/编译/上机/E2E）暂缓，待办与执行手册见 `design/doing/101_硬件终端_ESP32-S3_后续实施待办与执行手册.md`（DOC-130，HW-001~013）。

## 代码复用说明（不重复造轮子）

| 模块 | 来源 | 说明 |
|------|------|------|
| 板级 BSP：`main/esp32_s3_szp.c/.h` | **立创实战派 ESP32-S3 官方例程**（`12-speech_recognition`；2026-12-19 与官方网盘 `立创实战派ESP32-S3-例程-IDF5.4.zip` 逐字节核对一致，仅 LF/CRLF 差异） | I2C、PCA9557（PA/LCD_CS）、ST7789+LVGL 8+FT5x06 触摸、ES8311/ES7210 音频（`bsp_get_feed_data` 录音）、SPIFFS、QMI8658 |
| WAV 头：`main/format_wav.h` | 官方例程 `04-audio_es7210`（Espressif CC0/Unlicense） | `wav_header_t` / `WAV_HEADER_PCM_DEFAULT`（`wav.c` 薄封装） |
| MP3 播放 | 官方例程 `11-mp3_player` 同款方案 + `chmorgan/esp-audio-player ~1.0.7` | `board.c` 仅做回调配置（`bsp_i2s_write` / `bsp_codec_set_fs` / `bsp_codec_mute_set` + `pa_en`），TTS 存 `/spiffs/tts.mp3` 后 `audio_player_play(FILE*)` |
| UI 库 | `lvgl/lvgl ~8.3.0` + `espressif/esp_lvgl_port ~1.4.0` | 版本对齐官方例程 |
| **本项目自研（业务层）** | `main.c`、`device_client.c/.h`、`sse_parser.c/.h`、`board.c`（仅应用 UI 适配/录音/播放封装） | 设备生命周期、HMAC 续期、孩子选择、REST/SSE 对话、风险/休息态处理 |

许可证与版权声明见 `THIRD_PARTY_NOTICES.md` 与 `THIRD_PARTY_LICENSE_maker_community.txt`。

## 功能范围（P0）

- WiFi 2.4G 连接（Kconfig 预置；P1 SoftAP 门户）
- 设备生命周期：`report/online`（首次免 token，NVS 持久化 deviceToken/secret）→ 30s 心跳 → `config/pull`（`children` + `preferences.volume/voicePersona`）→ token 过期 `report/renew`（deviceSecret HMAC-SHA256）
- 孩子选择：单孩自动；多孩触摸屏选择（或 `defaultProfileId`）
- 会话身份：`POST /api/v1/device/dialogue/session` → 孩子 2h accessToken（RAM；空闲 2 分钟清除）
- 对话：按住说话（触屏 / BOOT）→ 16k WAV → `voice/analyze` → `chat/sessions` + `messages` SSE → 分句 `tts/synthesize` → MP3 播放 + 字幕
- 事件：`risk`（riskLevel≥2 拥抱表情、不展示内部 content、S0 静默）、`usage_limit` 休息页、`usage_warning`、`error`

## 构建与烧录

```bash
# 1) 安装 ESP-IDF（一次性；红线 #5，先确认）
mkdir -p ~/esp && cd ~/esp
git clone -b v5.4 --recursive https://github.com/espressif/esp-idf.git
cd esp-idf && ./install.sh esp32s3 && . ./export.sh

# 2) 配置并编译（WiFi/服务器地址/deviceCode/sn）
cd firmware/esp32-terminal
idf.py set-target esp32s3
idf.py menuconfig      # BoBo Terminal (toC ESP32-S3)
idf.py build
idf.py -p /dev/tty.usbserial-XXXX flash monitor
```

## 首次构建/上机注意

- 本工程**尚未在本机编译验证**（本机未安装 ESP-IDF、无真机）。板级 BSP 已对齐 IDF 5.4 官方案例版本（新 I2C master 驱动 `driver/i2c_master.h` + 触摸/音频 `bus_handle`）；依赖版本：LVGL 8.3 / esp_lvgl_port 1.4 / esp_lcd_touch_ft5x06 1.0.7 / esp_codec_dev 1.3 / esp-audio-player 1.0.7；若 `idf.py build` 提示版本与 IDF 5.4 不兼容，按提示 `idf.py add-dependency` 调整。
- 官方网盘例程包（2026-12-19 逐文件复核）：`立创实战派ESP32-S3-例程-IDF5.4.zip` / `IDF5.1.zip` 已比对——`esp32_s3_szp.c/.h`（12-speech_recognition）与 `format_wav.h`（04-audio_es7210）与官方 IDF5.4 包内容完全一致（去 CRLF 后 SHA-256 相同）；依赖版本与官方 `dependencies.lock`（IDF 5.4.3）解析一致（LVGL 8.3.11 / esp_lvgl_port 1.4.0 / ft5x06 1.0.7 / esp_codec_dev 1.3.6 / esp-audio-player 1.0.7）。官方包内未附 BSP 许可证文件，许可说明见 `THIRD_PARTY_NOTICES.md`。
- 与官方例程 `sdkconfig` 的差异（应用侧有意保留）：本工程 `FREERTOS_HZ=1000`、主任务栈 8192、TLS 证书包 `DEFAULT_CMN`、Flash QIO 80M；官方 11/12 例程实测为 `FREERTOS_HZ=100` / 主任务栈 3584 / 证书包 `FULL` / Flash DIO 80M。分区表为 factory 4M + storage 3M（官方为 3M + 3M，12 例程另含 5168K model 分区）。
- 录音：复用 12-speech_recognition 官方 BSP 的 `bsp_get_feed_data(false, ...)`（4→3 通道输出），取 MIC1（`raw[3*i]`）；若实际板卡 mic 通道顺序不同调整 `board.c` 取样索引。
- 播放：TTS MP3 经 SPIFFS `/spiffs/tts.mp3` 交给官方 `esp-audio-player`；`pa_en(1)` 由播放器 PLAYING 回调触发（与 11-mp3_player 一致）。
- 中文字体默认使用 LVGL 内置 Montserrat（中文显示为占位），需按需引入中文字体并绑定 `lv_font`。
- 生产部署请使用 HTTPS（`esp_crt_bundle_attach` 已配置）。
- 设备绑定由 parent-h5「我的终端设备」完成（验证码页面展示/自动带入）。
