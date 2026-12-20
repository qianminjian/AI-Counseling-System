# Third-party notices — esp32-terminal 固件

本固件**复用**以下开源代码/组件（遵循各自许可证）：

## 1. 立创实战派 ESP32-S3 官方例程（BSP 与 WAV 头）
- 文件：`main/esp32_s3_szp.c`、`main/esp32_s3_szp.h`（取自官方 `12-speech_recognition/main/`）、`main/format_wav.h`（取自官方 `04-audio_es7210/main/`）；当前为 **IDF 5.4 兼容版**（新 I2C master 驱动 `driver/i2c_master.h` + 触摸/音频 `bus_handle`）
- 来源（2026-12-19 官方包逐文件复核）：官方百度网盘 `01-例程/立创实战派ESP32-S3-例程-IDF5.4.zip`（包内路径 `szpi-s3-esp/12-speech_recognition/main/`、`szpi-s3-esp/04-audio_es7210/main/`；官方 wiki：`https://wiki.lckfb.com/zh-hans/szpi-esp32s3/open-source-software`）。三个文件与官方包**内容完全一致**（仅本仓统一 LF、官方 CRLF；去 CRLF 后 SHA-256：`esp32_s3_szp.c` `b0391eb26f32ae7a656cec862946f2901ba035180ea555a8c5221e0a627d3f50`、`esp32_s3_szp.h` `2b6850bf3fde2eb19fd29a51efb8e32a598671a9656edd7779bbb04efa80bb18`、`format_wav.h` `de2b043a1af46b3753ec872cbe3bae3ac78f79081f00d5e123d90a63e8fc6ce6`）；前序参考镜像 `https://github.com/maker-community/lcsc-shizhanpi-esp32s3-examples`（MIT）与 Gitee `https://gitee.com/zhanghaogit/lichuang-esp32s3-demo`（IDF5.4）均核对与官方一致
- 许可证：官方 IDF5.4 例程包根目录及上述例程**未附 LICENSE/README 版权声明**，BSP 源文件头也无许可证标识；MIT License 依据来自内容一致的社区镜像 `maker-community/lcsc-shizhanpi-esp32s3-examples`，Copyright (c) 2025 创客社区（Hacker space），全文见 `THIRD_PARTY_LICENSE_maker_community.txt`
- `format_wav.h` 原文件头声明：SPDX-FileCopyrightText 2022 Espressif Systems，SPDX-License-Identifier Unlicense OR CC0-1.0
- 用途：I2C/PCA9557/LCD(ST7789)+LVGL 8/触摸(FT5x06)/ES8311+ES7210 音频/SPIFFS 的板级初始化、`bsp_get_feed_data` 录音采集、`pa_en/bsp_codec_*` 播放控制

## 2. ESP Component Manager 依赖（构建时自动下载，未拷入仓库）
| 组件 | 许可证 | 用途 |
|------|--------|------|
| `lvgl/lvgl` ~8.3.0 | MIT | UI 图形库 |
| `espressif/esp_lvgl_port` ~1.4.0 | Apache-2.0 | LVGL 显示/触摸移植层 |
| `espressif/esp_lcd_touch_ft5x06` ~1.0.7 | Apache-2.0 | 触摸驱动 |
| `espressif/esp_codec_dev` ~1.3.0 | Apache-2.0 | ES8311/ES7210 编解码驱动 |
| `chmorgan/esp-audio-player` ~1.0.7 | Apache-2.0（Copyright 2021 Espressif / 2022 Chris Morgan） | MP3 文件播放（`audio_player_play(FILE*)`） |

> 官方 IDF5.4 例程包 `dependencies.lock` 记录 IDF 5.4.3，解析版本：`lvgl 8.3.11` / `esp_lvgl_port 1.4.0` / `esp_lcd_touch_ft5x06 1.0.7`（+`esp_lcd_touch 1.2.1`）/ `esp_codec_dev 1.3.6` / `esp-audio-player 1.0.7`（+`esp-libhelix-mp3 1.0.3`），与本工程约束一致。**2026-12-20 实建锁定（本仓 `dependencies.lock`，IDF 5.4.5）**：组件版本同上（`lvgl 8.3.11` / `esp_lvgl_port 1.4.0` / `esp_lcd_touch_ft5x06 1.0.7` / `esp_lcd_touch 1.2.1` / `esp_codec_dev 1.3.6` / `esp-audio-player 1.0.7` / `esp-libhelix-mp3 1.0.3` / `idf 5.4.5`），已通过首次 `idf.py build`。

## 3. 中文字体资产（2026-12-20，HW-004）

- 文件：`main/lv_font_chinese_16.c`（LVGL 8 格式，16px / 1bpp，符号集 = GB2312 汉字 6763 + ASCII + 常用中英文标点 + 固件 UI 文案用字，共 6897 字符，约 0.3MB 二进制数据）
- 来源字体：**Noto Sans SC Regular**（`NotoSansSC-Regular.otf`，`https://github.com/notofonts/noto-cjk`，Sans/SubsetOTF/SC）
- 许可证：**SIL Open Font License 1.1**（OFL-1.1），全文见 `THIRD_PARTY_LICENSE_NotoSansSC_OFL.txt`
- 生成工具：`lv_font_conv@1.5.2`（MIT，构建期一次性子集化工具，未进入仓库依赖）
- 用途：LVGL 中文 UI 文案、孩子昵称、AI 字幕与设备码展示；字符集覆盖 GB2312 日常用语

## 4. 本项目自研部分

- `main.c`（设备生命周期/状态机/SSE 事件处理）、`device_client.c/.h`（REST/SSE 业务协议）、`sse_parser.c/.h`、`sentence_splitter.c/.h`（流式分句，宿主单测）、`protocol_utils.c/.h`（情绪映射/设备码校验，宿主单测）、`tts_player.c/.h`（分句 TTS 队列/播放任务）、`board.c`（应用 UI 适配 + 录音/播放封装）、`wav.c/.h`（WAV 头封装）
- 上述自研部分不包含官方 BSP 的板级驱动实现（均已复用官方例程代码）。
- 宿主单测：`firmware/esp32-terminal/tests/run_host_tests.sh`（`sentence_splitter` / `protocol_utils` / `sse_parser` / `wav`，63 检查项）；设备码生成/校验脚本：`scripts/gen-device-code.py`。
