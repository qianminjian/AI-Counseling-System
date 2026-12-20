# 复用官方例程 BSP（esp32_s3_szp.c/.h，MIT，见 THIRD_PARTY_NOTICES.md）；
# main 组件不显式 REQUIRE：ESP-IDF 对 main 自动依赖全部组件（与官方例程 CMake 写法一致）
idf_component_register(
    SRCS
        "main.c"
        "device_client.c"
        "sse_parser.c"
        "sentence_splitter.c"
        "protocol_utils.c"
        "tts_player.c"
        "wav.c"
        "board.c"
        "lv_font_chinese_16.c"
        "esp32_s3_szp.c"
    INCLUDE_DIRS "."
)

# 运行期把 TTS MP3 写入 /spiffs/tts.mp3 后交给官方 esp-audio-player 播放（同 11-mp3_player 配置）
spiffs_create_partition_image(storage ../spiffs FLASH_IN_PROJECT)
