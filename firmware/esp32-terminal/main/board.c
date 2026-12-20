/**
 * 板级适配层（doing/100 §5.1/§5.4/§5.6，HW-004/005/006/008/009）
 * 复用立创实战派 ESP32-S3 官方例程 BSP（esp32_s3_szp.c/.h）与官方 MP3 播放方案
 * （chmorgan/esp-audio-player ~1.0.7，配置方式同 11-mp3_player/app_ui.c）。
 * 本文件只保留应用特有部分：中文对话 UI（LVGL 8.3 + 常用字子集字体）、
 * 按住说话录音 WAV（含倒计时）、TTS MP3 播放封装。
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

LV_FONT_DECLARE(lv_font_chinese_16)

/* ---------- UI（LVGL 8.3，与官方例程 lvgl/lvgl ~8.3.0 + esp_lvgl_port ~1.4.0 对齐） ---------- */
static lv_obj_t *s_title_label;
static lv_obj_t *s_body_label;
static lv_obj_t *s_hint_label;
static lv_obj_t *s_reply_cont;
static lv_obj_t *s_reply_label;
static lv_obj_t *s_children_box;
static lv_obj_t *s_talk_btn;
static lv_obj_t *s_skip_btn;
static lv_obj_t *s_listen_bar;

static ui_talk_cb_t s_talk_cb;
static ui_child_cb_t s_child_cb;
static ui_skip_cb_t s_skip_cb;
static term_child_t s_ui_children[TERM_MAX_CHILDREN];
static int s_ui_child_count;
static int s_ui_child_page;
static bool s_input_enabled = true;
static bool s_hug_mode = false;

#define UI_REPLY_CAP 4096
static char s_ui_reply[UI_REPLY_CAP];

static void set_visible(lv_obj_t *obj, bool visible) {
    if (!obj) return;
    if (visible) {
        lv_obj_clear_flag(obj, LV_OBJ_FLAG_HIDDEN);
    } else {
        lv_obj_add_flag(obj, LV_OBJ_FLAG_HIDDEN);
    }
}

static void apply_font(lv_obj_t *obj) {
    if (obj) {
        lv_obj_set_style_text_font(obj, &lv_font_chinese_16, 0);
    }
}

static void on_talk_btn_event(lv_event_t *e) {
    lv_event_code_t code = lv_event_get_code(e);
    if (!s_input_enabled) {
        return;
    }
    if (code == LV_EVENT_PRESSED && s_talk_cb) {
        s_talk_cb(true);
    } else if ((code == LV_EVENT_RELEASED || code == LV_EVENT_PRESS_LOST) && s_talk_cb) {
        s_talk_cb(false);
    }
}

static void on_child_btn_event(lv_event_t *e) {
    int idx = (int)(intptr_t)lv_event_get_user_data(e);
    if (s_child_cb && idx >= 0 && idx < s_ui_child_count) {
        s_child_cb(idx);
    }
}

static void on_skip_btn_event(lv_event_t *e) {
    (void)e;
    if (s_skip_cb) {
        s_skip_cb();
    }
}

static void on_more_btn_event(lv_event_t *e);

static void rebuild_children_box(void) {
    if (!s_children_box) return;
    lv_obj_clean(s_children_box);
    const int per_page = 4;
    int pages = (s_ui_child_count + per_page - 1) / per_page;
    if (pages < 1) pages = 1;
    if (s_ui_child_page >= pages) s_ui_child_page = 0;
    int start = s_ui_child_page * per_page;
    int n = s_ui_child_count - start;
    if (n > per_page) n = per_page;
    for (int i = 0; i < n; i++) {
        int idx = start + i;
        lv_obj_t *btn = lv_btn_create(s_children_box);
        lv_obj_set_size(btn, 140, 78);
        lv_obj_set_pos(btn, (i % 2) * 148, (i / 2) * 84);
        lv_obj_add_event_cb(btn, on_child_btn_event, LV_EVENT_CLICKED, (void *)(intptr_t)idx);
        lv_obj_t *lab = lv_label_create(btn);
        lv_label_set_text(lab, s_ui_children[idx].nickname[0] ? s_ui_children[idx].nickname : "小朋友");
        lv_label_set_long_mode(lab, LV_LABEL_LONG_DOT);
        lv_obj_set_width(lab, 124);
        lv_obj_center(lab);
        apply_font(lab);
    }
    if (pages > 1) {
        lv_obj_t *more = lv_btn_create(s_children_box);
        lv_obj_set_size(more, 140, 22);
        lv_obj_set_pos(more, 80, 168);
        bool has_next = (s_ui_child_page + 1 < pages);
        lv_obj_add_event_cb(more, on_more_btn_event, LV_EVENT_CLICKED, (void *)(intptr_t)(has_next ? 1 : 0));
        lv_obj_t *lab = lv_label_create(more);
        lv_label_set_text(lab, has_next ? "下一页" : "上一页");
        lv_obj_center(lab);
        apply_font(lab);
    }
}

static void on_more_btn_event(lv_event_t *e) {
    int has_next = (int)(intptr_t)lv_event_get_user_data(e);
    int pages = (s_ui_child_count + 3) / 4;
    if (pages < 1) pages = 1;
    if (has_next) {
        s_ui_child_page = (s_ui_child_page + 1) % pages;
    } else {
        s_ui_child_page = (s_ui_child_page - 1 + pages) % pages;
    }
    rebuild_children_box();
}

static void lvgl_ui_init(void) {
    lv_obj_t *scr = lv_scr_act();
    lv_obj_set_style_bg_color(scr, lv_color_hex(0xFAF9F6), 0);
    lv_obj_set_style_text_color(scr, lv_color_hex(0x2B2B2B), 0);
    lv_obj_set_style_text_font(scr, &lv_font_chinese_16, 0);
    lv_obj_clear_flag(scr, LV_OBJ_FLAG_SCROLLABLE);

    s_title_label = lv_label_create(scr);
    lv_label_set_text(s_title_label, "波波小伙伴");
    lv_label_set_long_mode(s_title_label, LV_LABEL_LONG_DOT);
    lv_obj_set_width(s_title_label, 300);
    lv_obj_set_style_text_align(s_title_label, LV_TEXT_ALIGN_CENTER, 0);
    lv_obj_align(s_title_label, LV_ALIGN_TOP_MID, 0, 6);
    apply_font(s_title_label);

    s_body_label = lv_label_create(scr);
    lv_label_set_text(s_body_label, "");
    lv_label_set_long_mode(s_body_label, LV_LABEL_LONG_WRAP);
    lv_obj_set_width(s_body_label, 296);
    lv_obj_set_style_text_align(s_body_label, LV_TEXT_ALIGN_CENTER, 0);
    lv_obj_align(s_body_label, LV_ALIGN_TOP_MID, 0, 32);
    apply_font(s_body_label);

    s_reply_cont = lv_obj_create(scr);
    lv_obj_set_size(s_reply_cont, 300, 118);
    lv_obj_align(s_reply_cont, LV_ALIGN_TOP_MID, 0, 32);
    lv_obj_set_style_bg_opa(s_reply_cont, LV_OPA_TRANSP, 0);
    lv_obj_set_style_border_width(s_reply_cont, 0, 0);
    lv_obj_set_style_pad_all(s_reply_cont, 0, 0);
    lv_obj_set_scrollbar_mode(s_reply_cont, LV_SCROLLBAR_MODE_OFF);
    lv_obj_add_flag(s_reply_cont, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_set_scroll_dir(s_reply_cont, LV_DIR_VER);
    lv_obj_add_flag(s_reply_cont, LV_OBJ_FLAG_HIDDEN);

    s_reply_label = lv_label_create(s_reply_cont);
    lv_label_set_text(s_reply_label, "");
    lv_label_set_long_mode(s_reply_label, LV_LABEL_LONG_WRAP);
    lv_obj_set_width(s_reply_label, 292);
    lv_obj_align(s_reply_label, LV_ALIGN_TOP_LEFT, 0, 0);
    apply_font(s_reply_label);

    s_listen_bar = lv_bar_create(scr);
    lv_obj_set_size(s_listen_bar, 260, 10);
    lv_obj_align(s_listen_bar, LV_ALIGN_TOP_MID, 0, 142);
    lv_bar_set_range(s_listen_bar, 0, 12000);
    lv_obj_add_flag(s_listen_bar, LV_OBJ_FLAG_HIDDEN);

    s_hint_label = lv_label_create(scr);
    lv_label_set_text(s_hint_label, "");
    lv_label_set_long_mode(s_hint_label, LV_LABEL_LONG_WRAP);
    lv_obj_set_width(s_hint_label, 296);
    lv_obj_set_style_text_align(s_hint_label, LV_TEXT_ALIGN_CENTER, 0);
    lv_obj_set_style_text_color(s_hint_label, lv_color_hex(0xD97706), 0);
    lv_obj_align(s_hint_label, LV_ALIGN_TOP_MID, 0, 158);
    lv_obj_add_flag(s_hint_label, LV_OBJ_FLAG_HIDDEN);
    apply_font(s_hint_label);

    s_children_box = lv_obj_create(scr);
    lv_obj_set_size(s_children_box, 300, 192);
    lv_obj_align(s_children_box, LV_ALIGN_TOP_MID, 0, 34);
    lv_obj_set_style_bg_opa(s_children_box, LV_OPA_TRANSP, 0);
    lv_obj_set_style_border_width(s_children_box, 0, 0);
    lv_obj_set_style_pad_all(s_children_box, 2, 0);
    lv_obj_set_scrollbar_mode(s_children_box, LV_SCROLLBAR_MODE_OFF);
    lv_obj_add_flag(s_children_box, LV_OBJ_FLAG_HIDDEN);

    s_talk_btn = lv_btn_create(scr);
    lv_obj_set_size(s_talk_btn, 180, 48);
    lv_obj_align(s_talk_btn, LV_ALIGN_BOTTOM_MID, 0, -8);
    lv_obj_add_event_cb(s_talk_btn, on_talk_btn_event, LV_EVENT_ALL, NULL);
    lv_obj_t *btn_label = lv_label_create(s_talk_btn);
    lv_label_set_text(btn_label, "按住说话");
    lv_obj_center(btn_label);
    apply_font(btn_label);

    s_skip_btn = lv_btn_create(scr);
    lv_obj_set_size(s_skip_btn, 116, 42);
    lv_obj_align(s_skip_btn, LV_ALIGN_BOTTOM_MID, 0, -8);
    lv_obj_add_event_cb(s_skip_btn, on_skip_btn_event, LV_EVENT_CLICKED, NULL);
    lv_obj_t *skip_label = lv_label_create(s_skip_btn);
    lv_label_set_text(skip_label, "跳过");
    lv_obj_center(skip_label);
    apply_font(skip_label);
    lv_obj_add_flag(s_skip_btn, LV_OBJ_FLAG_HIDDEN);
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
    xEventGroupSetBits(s_play_ev, PLAY_IDLE_BIT);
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

void board_set_skip_callback(ui_skip_cb_t skip_cb) {
    s_skip_cb = skip_cb;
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
static void ui_update_listening(uint32_t elapsed_ms, uint32_t max_ms) {
    if (!lvgl_port_lock(0)) return;
    if (s_body_label) {
        char text[96];
        snprintf(text, sizeof(text), "正在听… %.1f / %.1f 秒",
                 (double)elapsed_ms / 1000.0, (double)max_ms / 1000.0);
        lv_label_set_text(s_body_label, text);
    }
    if (s_listen_bar) {
        lv_bar_set_value(s_listen_bar, (int32_t)(elapsed_ms > max_ms ? max_ms : elapsed_ms), LV_ANIM_OFF);
    }
    lvgl_port_unlock();
}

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
    int64_t last_ui_ms = -1000;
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
        if (elapsed - last_ui_ms >= 100) {
            ui_update_listening((uint32_t)elapsed, max_ms);
            last_ui_ms = elapsed;
        }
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
    if (stop_flag && *stop_flag) {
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
    esp_err_t err = audio_player_play(rf); /* ESP_OK 后由播放器负责 fclose(fp) */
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
            /* 等播放器回到 IDLE，避免下一句队列播放与旧解码竞争 */
            if (xEventGroupWaitBits(s_play_ev, PLAY_IDLE_BIT, pdTRUE, pdFALSE,
                                    pdMS_TO_TICKS(800)) & PLAY_IDLE_BIT) {
                break;
            }
            break;
        }
        waited_ms += 100;
    }
    pa_en(0);
    return ok;
}

/* ---------- UI 更新接口 ---------- */
void ui_show_boot(const char *title, const char *body) {
    if (!lvgl_port_lock(0)) return;
    set_visible(s_talk_btn, false);
    set_visible(s_skip_btn, false);
    set_visible(s_children_box, false);
    set_visible(s_reply_cont, false);
    set_visible(s_listen_bar, false);
    set_visible(s_hint_label, false);
    set_visible(s_body_label, true);
    if (s_title_label && title) lv_label_set_text(s_title_label, title);
    if (s_body_label && body) lv_label_set_text(s_body_label, body);
    lvgl_port_unlock();
}

void ui_show_unbound(const char *device_code) {
    if (!lvgl_port_lock(0)) return;
    char body[256];
    snprintf(body, sizeof(body),
             "请在家长端「我的终端设备」\n完成绑定\n\n设备码：%s",
             (device_code && device_code[0]) ? device_code : "未配置");
    set_visible(s_talk_btn, false);
    set_visible(s_skip_btn, false);
    set_visible(s_children_box, false);
    set_visible(s_reply_cont, false);
    set_visible(s_listen_bar, false);
    set_visible(s_body_label, true);
    set_visible(s_hint_label, false);
    if (s_title_label) lv_label_set_text(s_title_label, "波波小伙伴");
    if (s_body_label) lv_label_set_text(s_body_label, body);
    lvgl_port_unlock();
}

void ui_show_no_children(void) {
    ui_show_boot("波波小伙伴", "请家长先在家长端\n创建孩子档案");
}

void ui_show_children(const term_child_t *children, int count) {
    if (!lvgl_port_lock(0)) return;
    int n = count;
    if (n > TERM_MAX_CHILDREN) n = TERM_MAX_CHILDREN;
    if (n < 0) n = 0;
    for (int i = 0; i < n; i++) {
        s_ui_children[i] = children[i];
    }
    s_ui_child_count = n;
    s_ui_child_page = 0;
    set_visible(s_talk_btn, false);
    set_visible(s_skip_btn, false);
    set_visible(s_reply_cont, false);
    set_visible(s_listen_bar, false);
    set_visible(s_hint_label, false);
    set_visible(s_body_label, false);
    set_visible(s_children_box, true);
    if (s_title_label) lv_label_set_text(s_title_label, "谁在说话呀？");
    rebuild_children_box();
    lvgl_port_unlock();
}

void ui_show_idle(const char *nickname) {
    if (!lvgl_port_lock(0)) return;
    set_visible(s_children_box, false);
    set_visible(s_reply_cont, false);
    set_visible(s_skip_btn, false);
    set_visible(s_listen_bar, false);
    set_visible(s_hint_label, false);
    set_visible(s_body_label, true);
    set_visible(s_talk_btn, s_input_enabled);
    if (s_title_label) lv_label_set_text(s_title_label, nickname && nickname[0] ? nickname : "波波");
    if (s_body_label) lv_label_set_text(s_body_label, "按住说话");
    s_ui_reply[0] = '\0';
    if (s_reply_label) lv_label_set_text(s_reply_label, "");
    lvgl_port_unlock();
}

void ui_show_listening(void) {
    if (!lvgl_port_lock(0)) return;
    set_visible(s_children_box, false);
    set_visible(s_reply_cont, false);
    set_visible(s_skip_btn, false);
    set_visible(s_talk_btn, false);
    set_visible(s_hint_label, false);
    set_visible(s_body_label, true);
    set_visible(s_listen_bar, true);
    if (s_title_label) lv_label_set_text(s_title_label, "正在听");
    if (s_body_label) lv_label_set_text(s_body_label, "请说话，松开结束");
    if (s_listen_bar) lv_bar_set_value(s_listen_bar, 0, LV_ANIM_OFF);
    lvgl_port_unlock();
}

void ui_show_thinking(const char *recognized_text) {
    if (!lvgl_port_lock(0)) return;
    char body[384];
    if (recognized_text && recognized_text[0] && strlen(recognized_text) <= 300) {
        snprintf(body, sizeof(body), "波波正在想…\n「%s」", recognized_text);
    } else {
        snprintf(body, sizeof(body), "波波正在想…");
    }
    set_visible(s_children_box, false);
    set_visible(s_reply_cont, false);
    set_visible(s_skip_btn, false);
    set_visible(s_listen_bar, false);
    set_visible(s_talk_btn, false);
    set_visible(s_body_label, true);
    if (s_title_label) lv_label_set_text(s_title_label, "波波");
    if (s_body_label) lv_label_set_text(s_body_label, body);
    lvgl_port_unlock();
}

void ui_show_speaking(const char *nickname) {
    if (!lvgl_port_lock(0)) return;
    set_visible(s_children_box, false);
    set_visible(s_body_label, false);
    set_visible(s_listen_bar, false);
    set_visible(s_talk_btn, false);
    set_visible(s_reply_cont, true);
    set_visible(s_skip_btn, true);
    if (s_title_label) {
        if (s_hug_mode) {
            lv_label_set_text(s_title_label, "波波抱抱你");
        } else {
            lv_label_set_text(s_title_label, (nickname && nickname[0]) ? nickname : "波波");
        }
    }
    lvgl_port_unlock();
}

void ui_show_rest(const char *guidance) {
    if (!lvgl_port_lock(0)) return;
    set_visible(s_children_box, false);
    set_visible(s_reply_cont, false);
    set_visible(s_skip_btn, false);
    set_visible(s_listen_bar, false);
    set_visible(s_talk_btn, false);
    set_visible(s_hint_label, false);
    set_visible(s_body_label, true);
    if (s_title_label) lv_label_set_text(s_title_label, "休息一下");
    if (s_body_label) {
        lv_label_set_text(s_body_label,
                          (guidance && guidance[0]) ? guidance
                                                    : "今天聊天时间到啦，休息一下吧。\n明天再来找波波玩～");
    }
    lvgl_port_unlock();
}

void ui_show_hug(void) {
    if (!lvgl_port_lock(0)) return;
    set_visible(s_children_box, false);
    set_visible(s_reply_cont, false);
    set_visible(s_skip_btn, false);
    set_visible(s_listen_bar, false);
    set_visible(s_hint_label, false);
    set_visible(s_body_label, true);
    set_visible(s_talk_btn, s_input_enabled);
    if (s_title_label) lv_label_set_text(s_title_label, "波波");
    if (s_body_label) lv_label_set_text(s_body_label, "抱抱你，波波一直在这里陪着你");
    lvgl_port_unlock();
}

void ui_show_error(const char *message) {
    if (!lvgl_port_lock(0)) return;
    set_visible(s_children_box, false);
    set_visible(s_reply_cont, false);
    set_visible(s_skip_btn, false);
    set_visible(s_listen_bar, false);
    set_visible(s_body_label, true);
    set_visible(s_talk_btn, s_input_enabled);
    if (s_title_label) lv_label_set_text(s_title_label, "波波");
    if (s_body_label) lv_label_set_text(s_body_label, (message && message[0]) ? message : "网络开小差了，请再试一次");
    lvgl_port_unlock();
}

void ui_show_toast(const char *message) {
    if (!lvgl_port_lock(0)) return;
    if (s_hint_label) {
        lv_label_set_text(s_hint_label, (message && message[0]) ? message : "记得休息一下哦");
        set_visible(s_hint_label, true);
    }
    lvgl_port_unlock();
}

void ui_clear_toast(void) {
    if (!lvgl_port_lock(0)) return;
    if (s_hint_label) {
        lv_label_set_text(s_hint_label, "");
        set_visible(s_hint_label, false);
    }
    lvgl_port_unlock();
}

void ui_set_hug_mode(bool enabled) {
    s_hug_mode = enabled;
}

void ui_set_input_enabled(bool enabled) {
    s_input_enabled = enabled;
}

void ui_clear_reply(void) {
    if (!lvgl_port_lock(0)) return;
    s_ui_reply[0] = '\0';
    if (s_reply_label) lv_label_set_text(s_reply_label, "");
    lvgl_port_unlock();
}

void ui_append_reply(const char *text) {
    if (!text || !text[0]) return;
    if (!lvgl_port_lock(0)) return;
    size_t cur = strlen(s_ui_reply);
    size_t add = strlen(text);
    if (cur + add >= sizeof(s_ui_reply)) {
        add = sizeof(s_ui_reply) - 1 - cur;
    }
    if (add > 0) {
        memcpy(s_ui_reply + cur, text, add);
        s_ui_reply[cur + add] = '\0';
        if (s_reply_label) {
            lv_label_set_text(s_reply_label, s_ui_reply);
            if (s_reply_cont) {
                lv_obj_scroll_to_y(s_reply_cont, LV_COORD_MAX, LV_ANIM_OFF);
            }
        }
    }
    lvgl_port_unlock();
}
