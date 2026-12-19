/**
 * toC 终端对话固件 P0 MVP（doing/100 §5，TD-008）
 * 流程：WiFi → reportOnline（HMAC 续期）→ config/pull（孩子列表/偏好）→ 孩子选择 →
 *       dialogue/session（2h accessToken）→ 按住说话录音 WAV → voice/analyze →
 *       chat/sessions + SSE 流式回复 → 分句 tts/synthesize → MP3 播放 + 字幕。
 * 说明：本工程未在本机编译（需安装 ESP-IDF 5.4+），首次上机请按 README 校对依赖版本与板级 API。
 */
#include "app.h"
#include "board.h"
#include "board_pins.h"
#include "device_client.h"
#include "sdkconfig.h"

#include "esp_log.h"
#include "esp_event.h"
#include "esp_netif.h"
#include "esp_netif_sntp.h"
#include "esp_wifi.h"
#include "esp_heap_caps.h"
#include "esp_timer.h"
#include "nvs_flash.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "freertos/event_groups.h"
#include "driver/gpio.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static const char *TAG = "main";

term_ctx_t g_ctx;

static EventGroupHandle_t s_wifi_events;
#define WIFI_CONNECTED_BIT BIT0

static volatile bool g_talk_held = false;
static volatile bool g_talk_released = false;
static volatile int g_selected_child = -1;

static uint8_t *s_wav_buf = NULL;
static uint8_t *s_mp3_buf = NULL;
static char s_reply[4096];
static char s_status_body[512];

#define WAV_BUF_CAP (400 * 1024)
#define MP3_BUF_CAP (512 * 1024)

static int64_t now_ms(void) {
    return esp_timer_get_time() / 1000;
}

/* ---------- 说话按键（BOOT + 触屏共用状态） ---------- */
static void set_talk_state(bool held) {
    if (held && !g_talk_held) {
        g_talk_held = true;
        g_talk_released = false;
    } else if (!held && g_talk_held) {
        g_talk_held = false;
        g_talk_released = true;
    }
}

static void on_talk(bool pressed) {
    set_talk_state(pressed);
}

static void on_child(int index) {
    if (index >= 0 && index < TERM_MAX_CHILDREN) {
        g_selected_child = index;
    }
}

static void button_task(void *arg) {
    (void)arg;
    bool prev = false;
    while (true) {
        bool cur = board_boot_button_pressed();
        if (cur != prev) {
            prev = cur;
            set_talk_state(cur);
        }
        vTaskDelay(pdMS_TO_TICKS(20));
    }
}

/* ---------- WiFi / SNTP ---------- */
static void wifi_event_handler(void *arg, esp_event_base_t base, int32_t id, void *data) {
    (void)arg;
    (void)data;
    if (base == WIFI_EVENT && id == WIFI_EVENT_STA_START) {
        esp_wifi_connect();
    } else if (base == WIFI_EVENT && id == WIFI_EVENT_STA_DISCONNECTED) {
        ESP_LOGW(TAG, "wifi disconnected, retrying...");
        xEventGroupClearBits(s_wifi_events, WIFI_CONNECTED_BIT);
        esp_wifi_connect();
    } else if (base == IP_EVENT && id == IP_EVENT_STA_GOT_IP) {
        ESP_LOGI(TAG, "wifi connected");
        xEventGroupSetBits(s_wifi_events, WIFI_CONNECTED_BIT);
    }
}

static bool wifi_connect(void) {
    s_wifi_events = xEventGroupCreate();
    ESP_ERROR_CHECK(esp_netif_init());
    ESP_ERROR_CHECK(esp_event_loop_create_default());
    esp_netif_create_default_wifi_sta();
    wifi_init_config_t init_cfg = WIFI_INIT_CONFIG_DEFAULT();
    ESP_ERROR_CHECK(esp_wifi_init(&init_cfg));
    ESP_ERROR_CHECK(esp_event_handler_register(WIFI_EVENT, ESP_EVENT_ANY_ID, wifi_event_handler, NULL));
    ESP_ERROR_CHECK(esp_event_handler_register(IP_EVENT, IP_EVENT_STA_GOT_IP, wifi_event_handler, NULL));

    wifi_config_t wifi_cfg = {0};
    snprintf((char *)wifi_cfg.sta.ssid, sizeof(wifi_cfg.sta.ssid), "%s", CONFIG_TERMINAL_WIFI_SSID);
    snprintf((char *)wifi_cfg.sta.password, sizeof(wifi_cfg.sta.password), "%s", CONFIG_TERMINAL_WIFI_PASSWORD);
    wifi_cfg.sta.threshold.authmode = (strlen(CONFIG_TERMINAL_WIFI_PASSWORD) > 0) ? WIFI_AUTH_WPA2_PSK : WIFI_AUTH_OPEN;
    ESP_ERROR_CHECK(esp_wifi_set_mode(WIFI_MODE_STA));
    ESP_ERROR_CHECK(esp_wifi_set_config(WIFI_IF_STA, &wifi_cfg));
    ESP_ERROR_CHECK(esp_wifi_start());

    EventBits_t bits = xEventGroupWaitBits(s_wifi_events, WIFI_CONNECTED_BIT, pdFALSE, pdTRUE,
                                           pdMS_TO_TICKS(30000));
    return (bits & WIFI_CONNECTED_BIT) != 0;
}

static void sntp_sync(void) {
    esp_sntp_config_t cfg = ESP_NETIF_SNTP_DEFAULT_CONFIG("ntp.aliyun.com");
    if (esp_netif_sntp_init(&cfg) == ESP_OK) {
        esp_netif_sntp_sync_wait(pdMS_TO_TICKS(5000));
    }
}

/* ---------- SSE 回调 ---------- */
typedef struct {
    size_t len;
    bool usage_limit;
    bool risk_hug;
    bool got_done;
    bool stream_error;
    char last_emotion[24];
} sse_state_t;

static void on_sse_event(const char *type, const char *content, int risk_level, void *user) {
    sse_state_t *st = (sse_state_t *)user;
    if (!type) return;
    if (strcmp(type, "token") == 0) {
        size_t clen = strlen(content);
        if (st->len + clen < sizeof(s_reply) - 1) {
            memcpy(s_reply + st->len, content, clen);
            st->len += clen;
            s_reply[st->len] = '\0';
        }
        ui_append_reply(content);
    } else if (strcmp(type, "emotion") == 0) {
        if (content && content[0]) {
            snprintf(st->last_emotion, sizeof(st->last_emotion), "%s", content);
        }
    } else if (strcmp(type, "risk") == 0) {
        if (risk_level >= 2) {
            st->risk_hug = true;
            ui_status("BoBo", "hug...");
        }
    } else if (strcmp(type, "usage_limit") == 0) {
        st->usage_limit = true;
        snprintf(s_reply, sizeof(s_reply), "%s", content ? content : "");
        st->len = strlen(s_reply);
    } else if (strcmp(type, "done") == 0) {
        st->got_done = true;
    } else if (strcmp(type, "error") == 0) {
        st->stream_error = true;
    }
}

/* ---------- 分句 TTS 播放 ---------- */
static bool is_sentence_end(unsigned char c) {
    /* UTF-8 中文标点：。！？； 以及 ASCII !?;\n */
    return c == '!' || c == '?' || c == ';' || c == '\n';
}

static void speak_text(const char *text, const char *emotion) {
    if (!text || !text[0]) return;
    char seg[600];
    size_t seg_len = 0;
    const char *p = text;
    while (*p) {
        unsigned char c = (unsigned char)*p;
        if (seg_len < sizeof(seg) - 1) {
            seg[seg_len++] = (char)c;
            seg[seg_len] = '\0';
        }
        size_t char_len = 1;
        if ((c & 0xE0) == 0xC0) char_len = 2;
        else if ((c & 0xF0) == 0xE0) char_len = 3;
        else if ((c & 0xF8) == 0xF0) char_len = 4;
        /* 检查中文标点（3 字节） */
        bool end = is_sentence_end(c);
        if (!end && char_len == 3 && p[0] == 0xE3 && p[1] == 0x80 &&
            (p[2] == 0x82 || p[2] == 0x81)) { /* 。(U+3002, E3 80 82) / 、(E3 80 81) */
            end = true;
        }
        if (end || seg_len > 450) {
            seg[seg_len] = '\0';
            if (seg_len > 0) {
                size_t mp3_len = 0;
                if (dev_tts_synthesize(&g_ctx, seg, emotion, s_mp3_buf, MP3_BUF_CAP, &mp3_len) == 0 && mp3_len > 0) {
                    audio_play_mp3(s_mp3_buf, mp3_len, NULL);
                }
            }
            seg_len = 0;
            seg[0] = '\0';
        }
        p += char_len;
    }
    if (seg_len > 0) {
        seg[seg_len] = '\0';
        size_t mp3_len = 0;
        if (dev_tts_synthesize(&g_ctx, seg, emotion, s_mp3_buf, MP3_BUF_CAP, &mp3_len) == 0 && mp3_len > 0) {
            audio_play_mp3(s_mp3_buf, mp3_len, NULL);
        }
    }
}

/* ---------- 对话一轮 ---------- */
static void run_turn(const char *profile_id) {
    ui_status("BoBo", "Listening...");
    int wav_len = audio_record_wav(s_wav_buf, WAV_BUF_CAP, CONFIG_TERMINAL_RECORD_MAX_MS,
                                   NULL, &g_talk_released);
    if (wav_len <= WAV_HEADER_SIZE + 6400) { /* < 200ms 视为误触 */
        ui_status("BoBo", "Hold to talk");
        return;
    }
    ui_status("BoBo", "Thinking...");
    char text[512] = {0};
    char emotion[32] = {0};
    double conf = 0.0;
    int ret = dev_voice_analyze(&g_ctx, s_wav_buf, (size_t)wav_len, text, sizeof(text), emotion, sizeof(emotion), &conf);
    if (ret == 401 || ret == -1) {
        /* accessToken 过期/失效：重新兑换会话身份一次再试 */
        if (dev_open_session(&g_ctx, profile_id) == 0) {
            ret = dev_voice_analyze(&g_ctx, s_wav_buf, (size_t)wav_len, text, sizeof(text), emotion, sizeof(emotion), &conf);
        }
    }
    if (ret != 0 || text[0] == '\0') {
        ui_status("BoBo", "Didn't catch that, try again");
        return;
    }
    if (g_ctx.session_id[0] == '\0') {
        int cr = dev_create_session(&g_ctx, emotion);
        if (cr == 401) {
            if (dev_open_session(&g_ctx, profile_id) == 0) {
                dev_create_session(&g_ctx, emotion);
            }
        }
        if (g_ctx.session_id[0] == '\0') {
            ui_status("BoBo", "Cannot start chat");
            return;
        }
    }
    ui_show_idle(g_ctx.display_name);
    ui_status(g_ctx.display_name, "BoBo is thinking...");

    memset(s_reply, 0, sizeof(s_reply));
    sse_state_t st = {0};
    ui_append_reply("");
    int sse_ret = dev_send_message_sse(&g_ctx, text, emotion, conf, on_sse_event, &st);
    if (sse_ret != 0 && st.len == 0) {
        ui_status("BoBo", "Network busy, try again");
        return;
    }
    if (st.usage_limit) {
        ui_status("Rest", s_reply[0] ? s_reply : "Time to rest, see you tomorrow");
        speak_text(s_reply, "neutral");
        /* 休息态：返回外层后仍可继续等待；MVP 仅提示（与 H5 usage_limit 语义一致） */
        return;
    }
    if (st.risk_hug) {
        ui_status("BoBo", "hug...");
    }
    speak_text(s_reply, st.last_emotion[0] ? st.last_emotion : "neutral");
    if (st.risk_hug) {
        ui_status("BoBo", "hug...");
    } else {
        ui_show_idle(g_ctx.display_name);
    }
}

static bool pick_child(void) {
    static bool children_shown = false;
    if (g_ctx.child_count <= 0) {
        ui_status("BoBo", "Please create a child profile in parent app");
        return false;
    }
    if (g_ctx.child_count == 1) {
        g_selected_child = 0;
        children_shown = false;
        return true;
    }
    if (g_ctx.default_profile_id[0]) {
        for (int i = 0; i < g_ctx.child_count; i++) {
            if (strcmp(g_ctx.children[i].profile_id, g_ctx.default_profile_id) == 0) {
                g_selected_child = i;
                children_shown = false;
                return true;
            }
        }
    }
    if (g_selected_child >= 0 && g_selected_child < g_ctx.child_count) {
        children_shown = false;
        return true;
    }
    if (!children_shown) {
        ui_status("BoBo", "Who is talking?");
        ui_show_children(g_ctx.children, g_ctx.child_count);
        children_shown = true;
    }
    return false;
}

/* ---------- 主循环 ---------- */
void app_main(void) {
    esp_err_t ret = nvs_flash_init();
    if (ret == ESP_ERR_NVS_NO_FREE_PAGES || ret == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        nvs_flash_erase();
        nvs_flash_init();
    }

    dev_client_init(&g_ctx);

    s_wav_buf = heap_caps_malloc(WAV_BUF_CAP, MALLOC_CAP_SPIRAM);
    s_mp3_buf = heap_caps_malloc(MP3_BUF_CAP, MALLOC_CAP_SPIRAM);
    if (!s_wav_buf || !s_mp3_buf) {
        ESP_LOGE(TAG, "PSRAM allocation failed");
        return;
    }

    board_init();
    board_set_ui_callbacks(on_talk, on_child);
    board_set_volume(g_ctx.volume);
    xTaskCreate(button_task, "button", 3072, NULL, 5, NULL);

    ui_status("BoBo", "Connecting WiFi...");
    while (!wifi_connect()) {
        vTaskDelay(pdMS_TO_TICKS(5000));
    }
    sntp_sync();
    ui_status("BoBo", "Registering...");

    while (dev_report_online(&g_ctx) != 0) {
        vTaskDelay(pdMS_TO_TICKS(5000));
    }
    dev_config_pull(&g_ctx);
    board_set_volume(g_ctx.volume);
    ui_status("BoBo", "Waiting for parent binding...");

    int64_t last_heartbeat = now_ms();
    while (true) {
        if (now_ms() - last_heartbeat >= (int64_t)CONFIG_TERMINAL_HEARTBEAT_SECONDS * 1000) {
            if (dev_heartbeat(&g_ctx) != 0) {
                dev_report_online(&g_ctx);
            }
            dev_config_pull(&g_ctx);
            board_set_volume(g_ctx.volume);
            last_heartbeat = now_ms();
        }
        if (g_ctx.child_count <= 0) {
            ui_status("BoBo", "Waiting for parent binding...");
            vTaskDelay(pdMS_TO_TICKS(2000));
            continue;
        }
        if (!pick_child()) {
            vTaskDelay(pdMS_TO_TICKS(200));
            continue;
        }
        const char *profile_id = g_ctx.children[g_selected_child].profile_id;
        if (dev_open_session(&g_ctx, profile_id) != 0) {
            ui_status("BoBo", "Cannot start session, retry...");
            vTaskDelay(pdMS_TO_TICKS(3000));
            continue;
        }
        ui_show_idle(g_ctx.display_name);
        int64_t last_active = now_ms();

        while (true) {
            if (now_ms() - last_heartbeat >= (int64_t)CONFIG_TERMINAL_HEARTBEAT_SECONDS * 1000) {
                dev_heartbeat(&g_ctx);
                last_heartbeat = now_ms();
            }
            if (g_talk_held) {
                last_active = now_ms();
                run_turn(profile_id);
                last_active = now_ms();
                continue;
            }
            if (now_ms() - last_active > 120000) {
                /* 空闲 2 分钟：关闭会话并清除内存中的孩子身份（共享隐私） */
                dev_close_session(&g_ctx);
                memset(g_ctx.access_token, 0, sizeof(g_ctx.access_token));
                g_ctx.current_profile_id[0] = '\0';
                g_selected_child = -1;
                break;
            }
            vTaskDelay(pdMS_TO_TICKS(20));
        }
    }
}
