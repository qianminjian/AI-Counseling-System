/**
 * 板级适配层（P0）：复用立创实战派 ESP32-S3 官方例程 BSP（esp32_s3_szp.c/.h）
 * 与官方 MP3 播放方案（chmorgan/esp-audio-player，配置方式同 11-mp3_player/app_ui.c）。
 * 本文件只保留应用特有部分：对话 UI（LVGL 8.3）、按住说话录音 WAV、TTS MP3 播放封装。
 */
#include "board.h"
#include "board_pins.h"
#include "esp32_s3_szp.h"
#include "wav.h"
#include "audio_player.h"

#include "esp_log.h"
#include "esp_heap_caps.h"
#include "esp_timer.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "freertos/event_groups.h"
#include "driver/gpio.h"
#include "lvgl.h"

#include <stdio.h>
#include <string.h>

static const char *TAG = "board";

/* ---------- UI（LVGL 8.3，与官方例程 lvgl/lvgl ~8.3.0 + esp_lvgl_port ~1.4.0 对齐） ---------- */
static lv_obj_t *s_title_label;
static lv_obj_t *s_body_label;
static lv_obj_t *s_reply_label;
static lv_obj_t *s_children_box;
static lv_obj_t *s_talk_btn;
static ui_talk_cb_t s_talk_cb;
static ui_child_cb_t s_child_cb;
static term_child_t s_ui_children[TERM_MAX_CHILDREN];

static void on_talk_btn_event(lv_event_t *e) {
    lv_event_code_t code = lv_event_get_code(e);
    if (code == LV_EVENT_PRESSED && s_talk_cb) {
        s_talk_cb(true);
    } else if ((code == LV_EVENT_RELEASED || code == LV_EVENT_PRESS_LOST) && s_talk_cb) {
        s_talk_cb(false);
    }
}

static void on_child_btn_event(lv_event_t *e) {
    int idx = (int)(intptr_t)lv_event_get_user_data(e);
    if (s_child_cb) {
        s_child_cb(idx);
    }
}

static void lvgl_ui_init(void) {
    lv_obj_t *scr = lv_scr_act();
    lv_obj_set_style_bg_color(scr, lv_color_hex(0xFAF9F6), 0);

    s_title_label = lv_label_create(scr);
    lv_label_set_text(s_title_label, "BoBo");
    lv_obj_align(s_title_label, LV_ALIGN_TOP_MID, 0, 8);

    s_body_label = lv_label_create(scr);
    lv_label_set_text(s_body_label, "");
    lv_label_set_long_mode(s_body_label, LV_LABEL_LONG_WRAP);
    lv_obj_set_width(s_body_label, 300);
    lv_obj_align(s_body_label, LV_ALIGN_TOP_MID, 0, 36);

    s_reply_label = lv_label_create(scr);
    lv_label_set_text(s_reply_label, "");
    lv_label_set_long_mode(s_reply_label, LV_LABEL_LONG_WRAP);
    lv_obj_set_width(s_reply_label, 300);
    lv_obj_align(s_reply_label, LV_ALIGN_TOP_MID, 0, 80);

    s_children_box = lv_obj_create(scr);
    lv_obj_set_size(s_children_box, 300, 112);
    lv_obj_align(s_children_box, LV_ALIGN_BOTTOM_MID, 0, -4);
    lv_obj_set_flex_flow(s_children_box, LV_FLEX_FLOW_ROW_WRAP);
    lv_obj_add_flag(s_children_box, LV_OBJ_FLAG_HIDDEN);

    s_talk_btn = lv_btn_create(scr);
    lv_obj_set_size(s_talk_btn, 160, 48);
    lv_obj_align(s_talk_btn, LV_ALIGN_BOTTOM_MID, 0, -8);
    lv_obj_add_event_cb(s_talk_btn, on_talk_btn_event, LV_EVENT_ALL, NULL);
    lv_obj_t *btn_label = lv_label_create(s_talk_btn);
    lv_label_set_text(btn_label, LV_SYMBOL_AUDIO " Hold to Talk");
    lv_obj_center(btn_label);
}

/* ---------- 音频播放（复用官方 esp-audio-player 配置模式） ---------- */
static EventGroupHandle_t s_play_ev;
#define PLAY_IDLE_BIT BIT0
static bool s_player_ready = false;
static int s_volume = 70;

static esp_err_t player_mute_fn(AUDIO_PLAYER_MUTE_SETTING setting) {
    bsp_codec_mute_set(setting == AUDIO_PLAYER_MUTE);
    if (setting == AUDIO_PLAYER_UNMUTE) {
        bsp_codec_volume_set(s_volume, NULL);
    }
    return ESP_OK;
}

static esp_err_t player_write_fn(void *audio_buffer, size_t len, size_t *bytes_written, uint32_t timeout_ms) {
    return bsp_i2s_write(audio_buffer, len, bytes_written, timeout_ms);
}

static esp_err_t player_clk_fn(uint32_t rate, uint32_t bits_cfg, i2s_slot_mode_t ch) {
    return bsp_codec_set_fs(rate, bits_cfg, ch);
}

static void player_cb(audio_player_cb_ctx_t *ctx) {
    switch (ctx->audio_event) {
        case AUDIO_PLAYER_CALLBACK_EVENT_PLAYING:
            pa_en(1); /* 播放时打开功放 PA */
            break;
        case AUDIO_PLAYER_CALLBACK_EVENT_PAUSE:
            pa_en(0);
            break;
        case AUDIO_PLAYER_CALLBACK_EVENT_IDLE:
            pa_en(0);
            if (s_play_ev) {
                xEventGroupSetBits(s_play_ev, PLAY_IDLE_BIT);
            }
            break;
        default:
            break;
    }
}

static bool audio_player_init_once(void) {
    s_play_ev = xEventGroupCreate();
    if (!s_play_ev) {
        return false;
    }
    audio_player_config_t cfg = {0};
    cfg.mute_fn = player_mute_fn;
    cfg.write_fn = player_write_fn;
    cfg.clk_set_fn = player_clk_fn;
    cfg.priority = 1;
    if (audio_player_new(cfg) != ESP_OK) {
        ESP_LOGE(TAG, "audio_player_new failed");
        return false;
    }
    return audio_player_callback_register(player_cb, NULL) == ESP_OK;
}

/* ---------- 初始化 ---------- */
void board_init(void) {
    gpio_config_t key_cfg = {
        .pin_bit_mask = 1ULL << PIN_BOOT_BUTTON,
        .mode = GPIO_MODE_INPUT,
        .pull_up_en = GPIO_PULLUP_ENABLE,
    };
    gpio_config(&key_cfg);

    /* 官方例程 12-speech_recognition 初始化顺序 */
    bsp_i2c_init();
    pca9557_init();
    bsp_lvgl_start();
    bsp_spiffs_mount();
    bsp_codec_init();
    board_set_volume(s_volume);
    s_player_ready = audio_player_init_once();

    if (lvgl_port_lock(0)) {
        lvgl_ui_init();
        lvgl_port_unlock();
    }
}

void board_set_ui_callbacks(ui_talk_cb_t talk_cb, ui_child_cb_t child_cb) {
    s_talk_cb = talk_cb;
    s_child_cb = child_cb;
}

bool board_boot_button_pressed(void) {
    return gpio_get_level(PIN_BOOT_BUTTON) == 0;
}

void board_set_volume(int volume) {
    if (volume < 0) volume = 0;
    if (volume > 100) volume = 100;
    s_volume = volume;
    bsp_codec_volume_set(s_volume, NULL);
}

/* ---------- 录音（复用官方 BSP bsp_get_feed_data 4 通道 ES7210 采集） ---------- */
int audio_record_wav(uint8_t *wav_buf, size_t max_bytes, uint32_t max_ms,
                     const volatile bool *stop_flag, const volatile bool *release_flag) {
    if (!wav_buf || max_bytes <= WAV_HEADER_SIZE) {
        return -1;
    }
    const size_t pcm_cap = max_bytes - WAV_HEADER_SIZE;
    /* TTS 播放后 codec 采样率可能被 esp-audio-player 改为 MP3 采样率；录音前恢复官方默认 16k 配置 */
    bsp_codec_set_fs(CODEC_DEFAULT_SAMPLE_RATE, CODEC_DEFAULT_BIT_WIDTH, CODEC_DEFAULT_CHANNEL);
    const int frames = 160; /* 10ms @ 16kHz */
    int16_t *raw = heap_caps_malloc(frames * ADC_I2S_CHANNEL * sizeof(int16_t),
                                    MALLOC_CAP_8BIT | MALLOC_CAP_SPIRAM);
    if (!raw) {
        ESP_LOGE(TAG, "record buffer alloc failed");
        return -1;
    }

    size_t pcm_len = 0;
    const int64_t start_ms = esp_timer_get_time() / 1000;
    while (pcm_len + (size_t)frames * sizeof(int16_t) <= pcm_cap) {
        int64_t elapsed = esp_timer_get_time() / 1000 - start_ms;
        if (elapsed >= (int64_t)max_ms) {
            break;
        }
        if (elapsed > 400 && release_flag && *release_flag) {
            break;
        }
        if (stop_flag && *stop_flag) {
            break;
        }
        /* 官方 12 BSP：读 4 通道原始数据，输出 3 通道（mic1, mic2, ref）交织 int16 */
        int buf_len = frames * ADC_I2S_CHANNEL * (int)sizeof(int16_t);
        if (bsp_get_feed_data(false, raw, buf_len) != ESP_OK) {
            break;
        }
        int16_t *dst = (int16_t *)(wav_buf + WAV_HEADER_SIZE + pcm_len);
        for (int i = 0; i < frames; i++) {
            dst[i] = raw[3 * i]; /* 取 MIC1 单声道 */
        }
        pcm_len += (size_t)frames * sizeof(int16_t);
    }
    heap_caps_free(raw);
    wav_write_header(wav_buf, (uint32_t)pcm_len, 16000, 1);
    return (int)(WAV_HEADER_SIZE + pcm_len);
}

/* ---------- TTS MP3 播放（复用官方 esp-audio-player，文件走 SPIFFS） ---------- */
bool audio_play_mp3(const uint8_t *mp3, size_t len, const volatile bool *stop_flag) {
    if (!s_player_ready || !mp3 || len == 0) {
        return false;
    }
    const char *path = "/spiffs/tts.mp3";
    FILE *wf = fopen(path, "wb");
    if (!wf) {
        ESP_LOGW(TAG, "open %s for write failed", path);
        return false;
    }
    size_t written = fwrite(mp3, 1, len, wf);
    fclose(wf);
    if (written != len) {
        return false;
    }
    FILE *rf = fopen(path, "rb");
    if (!rf) {
        return false;
    }
    xEventGroupClearBits(s_play_ev, PLAY_IDLE_BIT);
    esp_err_t err = audio_player_play(rf); /* 成/败均由播放器负责 fclose(fp) */
    if (err != ESP_OK) {
        fclose(rf);
        return false;
    }
    bool ok = false;
    int waited_ms = 0;
    while (waited_ms < 60000) {
        EventBits_t bits = xEventGroupWaitBits(s_play_ev, PLAY_IDLE_BIT, pdTRUE, pdFALSE,
                                               pdMS_TO_TICKS(100));
        if (bits & PLAY_IDLE_BIT) {
            ok = true;
            break;
        }
        if (stop_flag && *stop_flag) {
            audio_player_stop();
            break;
        }
        waited_ms += 100;
    }
    pa_en(0);
    return ok;
}

/* ---------- UI 更新接口 ---------- */
void ui_status(const char *title, const char *body) {
    if (!lvgl_port_lock(0)) return;
    if (s_title_label && title) lv_label_set_text(s_title_label, title);
    if (s_body_label && body) lv_label_set_text(s_body_label, body);
    lvgl_port_unlock();
}

void ui_append_reply(const char *text) {
    if (!text) return;
    if (!lvgl_port_lock(0)) return;
    if (s_reply_label) {
        const char *cur = lv_label_get_text(s_reply_label);
        char *buf = heap_caps_malloc(1536, MALLOC_CAP_SPIRAM);
        if (buf) {
            snprintf(buf, 1536, "%s%s", cur ? cur : "", text);
            lv_label_set_text(s_reply_label, buf);
            heap_caps_free(buf);
        }
    }
    lvgl_port_unlock();
}

void ui_show_children(const term_child_t *children, int count) {
    if (!lvgl_port_lock(0)) return;
    if (s_children_box) {
        lv_obj_clean(s_children_box);
        lv_obj_clear_flag(s_children_box, LV_OBJ_FLAG_HIDDEN);
        if (s_talk_btn) lv_obj_add_flag(s_talk_btn, LV_OBJ_FLAG_HIDDEN);
        int n = count > TERM_MAX_CHILDREN ? TERM_MAX_CHILDREN : count;
        for (int i = 0; i < n; i++) {
            s_ui_children[i] = children[i];
            lv_obj_t *btn = lv_btn_create(s_children_box);
            lv_obj_set_size(btn, 120, 40);
            lv_obj_add_event_cb(btn, on_child_btn_event, LV_EVENT_CLICKED, (void *)(intptr_t)i);
            lv_obj_t *lab = lv_label_create(btn);
            lv_label_set_text(lab, s_ui_children[i].nickname);
            lv_obj_center(lab);
        }
    }
    if (s_reply_label) lv_label_set_text(s_reply_label, "");
    lvgl_port_unlock();
}

void ui_show_idle(const char *nickname) {
    if (!lvgl_port_lock(0)) return;
    if (s_children_box) lv_obj_add_flag(s_children_box, LV_OBJ_FLAG_HIDDEN);
    if (s_talk_btn) lv_obj_clear_flag(s_talk_btn, LV_OBJ_FLAG_HIDDEN);
    if (s_title_label) lv_label_set_text(s_title_label, nickname && nickname[0] ? nickname : "BoBo");
    if (s_body_label) lv_label_set_text(s_body_label, "Hold to talk");
    if (s_reply_label) lv_label_set_text(s_reply_label, "");
    lvgl_port_unlock();
}
