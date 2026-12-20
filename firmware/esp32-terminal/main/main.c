/**
 * toC 终端对话固件 P0（doing/100 §5，HW-001~007）
 * 流程：WiFi → reportOnline（HMAC 续期）→ config/pull（孩子列表/偏好）→ 孩子选择 →
 *       dialogue/session（2h accessToken）→ 按住说话录音 WAV → voice/analyze →
 *       chat/sessions + SSE 流式回复 → 分句 TTS 队列 → MP3 播放 + 字幕。
 *
 * 2026-12-20（doing/101 HW-001~007）：
 * - SSE token 回调内增量分句 + TTS 队列/播放任务（首句不等整段回复）
 * - 全角标点/短句合并（sentence_splitter，宿主机单测覆盖）
 * - usage_limit 休息态锁定录音输入（直到次日/重启）
 * - 中文 UI 文案 + LVGL 常用汉字子集字体
 * - 未绑定页展示 11 位 deviceCode；已绑定无档案/多孩选择
 * - usage_warning / error / risk hug 压低音量 / TTS 失败重试一次
 * - config pull 401 自动 renew；心跳失败处理；SSE 读超时/中断处理
 */
#include "app.h"
#include "board.h"
#include "wav.h"
#include "board_pins.h"
#include "device_client.h"
#include "protocol_utils.h"
#include "sentence_splitter.h"
#include "sdkconfig.h"
#include "tts_player.h"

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
#include <time.h>

static const char *TAG = "main";

term_ctx_t g_ctx;

static EventGroupHandle_t s_wifi_events;
#define WIFI_CONNECTED_BIT BIT0

typedef enum {
    ST_BOOT = 0,
    ST_UNBOUND,
    ST_NO_CHILDREN,
    ST_SELECT_CHILD,
    ST_IDLE,
    ST_LISTENING,
    ST_RECOGNIZING,
    ST_THINKING,
    ST_SPEAKING,
    ST_REST,
    ST_HUG,
    ST_ERROR
} app_state_t;

typedef enum {
    MODE_UNBOUND = 0,
    MODE_NO_CHILD,
    MODE_SELECT,
    MODE_ACTIVE,
    MODE_REST
} app_mode_t;

static volatile app_state_t s_state = ST_BOOT;
static app_mode_t s_mode = MODE_UNBOUND;
static uint32_t s_rendered_children_sig = 0;
static uint32_t s_last_children_sig = 0;

static volatile bool g_talk_down = false;
static volatile bool g_talk_released = false;
static volatile int g_selected_child = -1;
static volatile bool s_force_refresh = false;
static bool s_rest_locked = false;
static char s_rest_date[16];

static uint8_t *s_wav_buf = NULL;
#define WAV_BUF_CAP (400 * 1024)

typedef struct {
    size_t len;
    bool usage_limit;
    bool usage_warning;
    bool risk_hug;
    bool got_done;
    bool stream_error;
    bool speaking_started;
    char last_emotion[24];
    char usage_text[256];
    char warning_text[160];
    uint32_t turn_seq;
    sentence_splitter_t splitter;
} sse_state_t;

static sse_state_t s_sse;

static int64_t now_ms(void) {
    return esp_timer_get_time() / 1000;
}

/* ---------- 当前日期（UTC+8，用于休息态次日解锁） ---------- */
static bool current_date_cst(char *out, size_t cap) {
    time_t now = time(NULL);
    if (now < 1700000000) {
        out[0] = '\0';
        return false;
    }
    time_t cst = now + 8 * 3600;
    struct tm tm_val;
    if (!gmtime_r(&cst, &tm_val)) {
        out[0] = '\0';
        return false;
    }
    if (strftime(out, cap, "%Y%m%d", &tm_val) == 0) {
        out[0] = '\0';
        return false;
    }
    return true;
}

static uint32_t children_signature(void) {
    uint32_t h = 2166136261u;
    for (int i = 0; i < g_ctx.child_count; i++) {
        const unsigned char *parts[2] = {
            (const unsigned char *)g_ctx.children[i].profile_id,
            (const unsigned char *)g_ctx.children[i].nickname,
        };
        for (int p = 0; p < 2; p++) {
            for (const unsigned char *s = parts[p]; *s; s++) {
                h = (h ^ *s) * 16777619u;
            }
            h = (h ^ 0x1f) * 16777619u;
        }
    }
    h = (h ^ (uint32_t)g_ctx.child_count) * 16777619u;
    return h;
}

static int child_index(const char *profile_id) {
    if (!profile_id || !profile_id[0]) {
        return -1;
    }
    for (int i = 0; i < g_ctx.child_count; i++) {
        if (strcmp(g_ctx.children[i].profile_id, profile_id) == 0) {
            return i;
        }
    }
    return -1;
}

/* ---------- 休息态（AC-TD-09 / HW-003） ---------- */
static void enter_rest_state(const char *guidance) {
    s_rest_locked = true;
    if (!current_date_cst(s_rest_date, sizeof(s_rest_date))) {
        s_rest_date[0] = '\0';
    }
    s_state = ST_REST;
    ui_set_input_enabled(false);
    ui_show_rest(guidance);
}

static bool rest_should_unlock(void) {
    if (!s_rest_locked) {
        return true;
    }
    char today[16];
    if (!current_date_cst(today, sizeof(today))) {
        return false;
    }
    if (s_rest_date[0] && strcmp(today, s_rest_date) != 0) {
        s_rest_locked = false;
        s_rest_date[0] = '\0';
        return true;
    }
    return false;
}

static void clear_rest_lock(void) {
    s_rest_locked = false;
    s_rest_date[0] = '\0';
}

/* ---------- 说话按键（BOOT + 触屏共用状态） ---------- */
static void set_talk_state(bool down) {
    if (down) {
        if (s_state == ST_REST) {
            return; /* 休息态禁用录音输入，直到次日/重启 */
        }
        if (!g_talk_down) {
            g_talk_down = true;
            g_talk_released = false;
            if (s_state == ST_SPEAKING || s_state == ST_THINKING || s_state == ST_RECOGNIZING) {
                /* 播放/思考期间按住说话：中断当前轮次（P0 简单打断） */
                tts_player_set_abort(true);
            }
        }
    } else if (g_talk_down) {
        g_talk_down = false;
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

static void on_skip(void) {
    if (s_state == ST_SPEAKING || s_state == ST_THINKING || s_state == ST_RECOGNIZING) {
        tts_player_set_abort(true);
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

static void wifi_init_sta(void) {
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
}

static bool wifi_wait_connected(uint32_t timeout_ms) {
    EventBits_t bits = xEventGroupWaitBits(s_wifi_events, WIFI_CONNECTED_BIT, pdTRUE, pdTRUE,
                                           pdMS_TO_TICKS(timeout_ms));
    return (bits & WIFI_CONNECTED_BIT) != 0;
}

static void sntp_sync(void) {
    esp_sntp_config_t cfg = ESP_NETIF_SNTP_DEFAULT_CONFIG("ntp.aliyun.com");
    if (esp_netif_sntp_init(&cfg) == ESP_OK) {
        esp_netif_sntp_sync_wait(pdMS_TO_TICKS(5000));
    }
}

/* ---------- SSE 事件与分句入队 ---------- */
static void enqueue_sentence_cb(const char *sentence, void *user) {
    sse_state_t *st = (sse_state_t *)user;
    if (!st || !sentence || !sentence[0]) {
        return;
    }
    if (st->usage_limit || tts_player_aborted() || st->turn_seq == 0) {
        return;
    }
    tts_player_enqueue(sentence, st->last_emotion[0] ? st->last_emotion : "neutral", st->turn_seq);
}

static void init_sse_state(uint32_t turn_seq) {
    memset(&s_sse, 0, sizeof(s_sse));
    s_sse.turn_seq = turn_seq;
    sentence_splitter_init(&s_sse.splitter, enqueue_sentence_cb, &s_sse);
}

static void on_sse_event(const char *type, const char *content, int risk_level, void *user) {
    sse_state_t *st = (sse_state_t *)user;
    if (!st || !type) return;
    if (strcmp(type, "token") == 0) {
        if (!st->speaking_started) {
            st->speaking_started = true;
            s_state = ST_SPEAKING;
            ui_show_speaking(g_ctx.display_name);
        }
        const char *txt = content ? content : "";
        if (st->len < (1u << 20)) {
            st->len += strlen(txt);
        }
        ui_append_reply(txt);
        sentence_splitter_feed(&st->splitter, txt);
    } else if (strcmp(type, "emotion") == 0) {
        if (content && content[0]) {
            snprintf(st->last_emotion, sizeof(st->last_emotion), "%s", content);
        }
    } else if (strcmp(type, "risk") == 0) {
        if (risk_level >= 2) {
            st->risk_hug = true;
            ui_set_hug_mode(true);
            int hug_vol = g_ctx.volume > 50 ? 50 : g_ctx.volume;
            board_set_volume(hug_vol);
            if (st->speaking_started) {
                ui_show_speaking(g_ctx.display_name);
            }
            /* 不展示内部 content（处置指令） */
        }
    } else if (strcmp(type, "usage_limit") == 0) {
        if (!st->usage_limit) {
            st->usage_limit = true;
            snprintf(st->usage_text, sizeof(st->usage_text), "%s",
                     (content && content[0]) ? content : "今天聊天时间到啦，休息一下吧。明天再来找波波玩～");
            /* 立即停止当前播报并锁定输入，SSE 读取随 abort 结束 */
            tts_player_set_abort(true);
            enter_rest_state(st->usage_text);
        }
    } else if (strcmp(type, "usage_warning") == 0) {
        if (!st->usage_warning && content && content[0]) {
            st->usage_warning = true;
            snprintf(st->warning_text, sizeof(st->warning_text), "%s", content);
            ui_show_toast(st->warning_text);
        }
    } else if (strcmp(type, "done") == 0) {
        st->got_done = true;
    } else if (strcmp(type, "error") == 0) {
        st->stream_error = true;
    }
}

/* ---------- 对话一轮（流式分句 TTS + 事件处理） ---------- */
static void finish_aborted_turn(void) {
    tts_player_wait_idle(400, false);
    board_set_volume(g_ctx.volume);
    if (!g_talk_down) {
        ui_set_input_enabled(true);
        ui_show_idle(g_ctx.display_name);
    }
    s_state = ST_IDLE;
}

static void run_turn(const char *profile_id) {
    uint32_t turn_seq = tts_player_begin_turn();
    char active_profile[48];
    snprintf(active_profile, sizeof(active_profile), "%s", profile_id ? profile_id : "");

    s_state = ST_LISTENING;
    ui_set_hug_mode(false);
    board_set_volume(g_ctx.volume);
    ui_set_input_enabled(true);
    ui_show_listening();
    g_talk_released = false;

    int wav_len = audio_record_wav(s_wav_buf, WAV_BUF_CAP, CONFIG_TERMINAL_RECORD_MAX_MS,
                                   NULL, &g_talk_released);
    if (wav_len <= WAV_HEADER_SIZE + 6400) { /* < 200ms 视为误触 */
        ESP_LOGI(TAG, "recording too short (%d bytes)", wav_len);
        ui_show_error("没听清，再说一次吧");
        s_state = ST_IDLE;
        return;
    }

    s_state = ST_RECOGNIZING;
    ui_show_thinking("");
    static char text[1536];
    memset(text, 0, sizeof(text));
    char emotion[32] = {0};
    double conf = 0.0;
    int rc = dev_voice_analyze(&g_ctx, s_wav_buf, (size_t)wav_len,
                               text, sizeof(text), emotion, sizeof(emotion), &conf);
    if (rc == 401) {
        if (dev_open_session(&g_ctx, active_profile) == 0) {
            rc = dev_voice_analyze(&g_ctx, s_wav_buf, (size_t)wav_len,
                                   text, sizeof(text), emotion, sizeof(emotion), &conf);
        }
    }
    if (tts_player_aborted()) {
        finish_aborted_turn();
        return;
    }
    if (rc != 0 || text[0] == '\0') {
        ESP_LOGW(TAG, "voice analyze failed rc=%d", rc);
        if (rc == 401 || rc == 403) s_force_refresh = true;
        const char *msg = "网络开小差了，请再说一次";
        if (rc == 401) msg = "登录状态失效，请稍后再试";
        else if (rc == 403) msg = "家长端绑定或孩子档案已更新";
        else if (rc == 429) msg = "说得太快啦，休息一下再试";
        ui_show_error(msg);
        s_state = ST_IDLE;
        return;
    }

    s_state = ST_THINKING;
    ui_show_thinking(text);
    if (g_ctx.session_id[0] == '\0') {
        int cr = dev_create_session(&g_ctx, emotion);
        if (cr == 401) {
            if (dev_open_session(&g_ctx, active_profile) == 0) {
                cr = dev_create_session(&g_ctx, emotion);
            }
        }
        if (cr != 0) {
            ESP_LOGW(TAG, "create session failed rc=%d", cr);
            if (cr == 401 || cr == 403) s_force_refresh = true;
            ui_show_error(cr == 403 ? "暂时无法开始聊天\n请家长检查设备绑定" : "网络开小差了，请再试一次");
            s_state = ST_IDLE;
            return;
        }
    }

    init_sse_state(turn_seq);
    ui_clear_reply();
    int sse_ret = -1;
    for (int attempt = 0; attempt < 2; attempt++) {
        if (tts_player_aborted()) break;
        if (attempt > 0) {
            init_sse_state(turn_seq);
            ui_clear_reply();
            ui_show_thinking(text);
            s_state = ST_THINKING;
        }
        sse_ret = dev_send_message_sse(&g_ctx, text, emotion, conf, on_sse_event, &s_sse,
                                       tts_player_abort_ptr());
        if (sse_ret == 401 && attempt == 0) {
            if (dev_open_session(&g_ctx, active_profile) == 0) {
                if (g_ctx.session_id[0] == '\0') {
                    if (dev_create_session(&g_ctx, emotion) != 0) break;
                }
                continue;
            }
        }
        break;
    }

    if (tts_player_aborted() && !s_sse.usage_limit) {
        finish_aborted_turn();
        return;
    }

    if (s_sse.usage_limit) {
        /* 休息引导：等待可能存在的旧播放停止后，解除 abort 播报引导语（可选），随后清会话身份 */
        tts_player_wait_idle(500, false);
        tts_player_set_abort(false);
        uint32_t seq = tts_player_begin_turn();
        if (s_sse.usage_text[0]) {
            tts_player_enqueue(s_sse.usage_text, "neutral", seq);
            tts_player_wait_idle(30000, false);
        }
        board_set_volume(g_ctx.volume);
        dev_close_session(&g_ctx);
        g_ctx.access_token[0] = '\0';
        g_ctx.current_profile_id[0] = '\0';
        g_ctx.display_name[0] = '\0';
        s_state = ST_REST;
        return;
    }

    if (!tts_player_aborted()) {
        sentence_splitter_finish(&s_sse.splitter);
    }
    bool error_cond = s_sse.stream_error || (sse_ret != 0 && s_sse.len == 0);
    if (error_cond) {
        if (sse_ret == 401 || sse_ret == 403) s_force_refresh = true;
        tts_player_wait_idle(45000, true);
        if (tts_player_aborted()) {
            finish_aborted_turn();
            return;
        }
        const char *msg = "网络开小差了，请再试一次";
        if (sse_ret == 401) msg = "登录状态失效，请稍后再试";
        else if (sse_ret == 403) msg = "暂时无法继续聊天，请家长检查设备绑定";
        else if (sse_ret == 429) msg = "说得太快啦，休息一下再试";
        board_set_volume(g_ctx.volume);
        ui_show_error(msg);
        s_state = ST_IDLE;
        return;
    }

    bool idle_ok = tts_player_wait_idle(60000, true);
    if (!idle_ok || tts_player_aborted()) {
        finish_aborted_turn();
        return;
    }
    board_set_volume(g_ctx.volume);
    if (s_sse.risk_hug) {
        ui_set_hug_mode(true);
        ui_set_input_enabled(true);
        ui_show_hug();
        s_state = ST_HUG;
    } else {
        ui_set_hug_mode(false);
        ui_set_input_enabled(true);
        ui_show_idle(g_ctx.display_name);
        s_state = ST_IDLE;
    }
}

/* ---------- 配置同步与后台心跳 ---------- */
static int pull_config_and_reconcile(int *change_flags) {
    if (change_flags) *change_flags = 0;
    int rc = dev_config_pull(&g_ctx);
    if (rc != 0) {
        ESP_LOGW(TAG, "config/pull failed rc=%d", rc);
        return rc;
    }
    if (s_state != ST_THINKING && s_state != ST_SPEAKING) {
        board_set_volume(g_ctx.volume);
    }
    int flags = 0;
    if (!g_ctx.bound || g_ctx.child_count <= 0) {
        if (g_ctx.session_id[0]) {
            dev_close_session(&g_ctx);
        }
        g_ctx.access_token[0] = '\0';
        g_ctx.current_profile_id[0] = '\0';
        g_ctx.display_name[0] = '\0';
        g_selected_child = -1;
        flags |= 1;
    } else if (g_ctx.current_profile_id[0]) {
        int idx = child_index(g_ctx.current_profile_id);
        if (idx < 0) {
            if (g_ctx.session_id[0]) {
                dev_close_session(&g_ctx);
            }
            g_ctx.access_token[0] = '\0';
            g_ctx.current_profile_id[0] = '\0';
            g_ctx.display_name[0] = '\0';
            g_selected_child = -1;
            flags |= 1;
        } else {
            const char *nick = g_ctx.children[idx].nickname;
            if (nick[0] && strcmp(g_ctx.display_name, nick) != 0) {
                snprintf(g_ctx.display_name, sizeof(g_ctx.display_name), "%s", nick);
                if (s_state == ST_IDLE) {
                    ui_show_idle(g_ctx.display_name);
                }
            }
            if (s_mode == MODE_ACTIVE) {
                g_selected_child = idx;
            }
        }
    } else if (g_selected_child >= g_ctx.child_count) {
        g_selected_child = -1;
        flags |= 2;
    }
    uint32_t sig = children_signature();
    if (sig != s_last_children_sig) {
        s_last_children_sig = sig;
        flags |= 2;
    }
    if (change_flags) *change_flags = flags;
    return 0;
}

static void periodic_network_tick(int64_t *last_hb_ms, int *change_flags) {
    if (change_flags) *change_flags = 0;
    int64_t interval = (int64_t)CONFIG_TERMINAL_HEARTBEAT_SECONDS * 1000;
    if (now_ms() - *last_hb_ms < interval) {
        return;
    }
    *last_hb_ms = now_ms();
    int hb = dev_heartbeat(&g_ctx);
    if (hb != 0) {
        ESP_LOGW(TAG, "heartbeat failed rc=%d", hb);
        if (hb == 404) {
            int rr = dev_report_online(&g_ctx);
            ESP_LOGW(TAG, "re-register after heartbeat 404 rc=%d", rr);
        }
    }
    int rc = pull_config_and_reconcile(change_flags);
    if (rc != 0) {
        ESP_LOGW(TAG, "config refresh failed rc=%d", rc);
    }
}

/* ---------- 主流程 ---------- */
void app_main(void) {
    esp_err_t ret = nvs_flash_init();
    if (ret == ESP_ERR_NVS_NO_FREE_PAGES || ret == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        nvs_flash_erase();
        nvs_flash_init();
    }

    dev_client_init(&g_ctx);

    board_init();
    board_set_ui_callbacks(on_talk, on_child);
    board_set_skip_callback(on_skip);
    board_set_volume(g_ctx.volume);

    if (!protocol_device_code_valid(g_ctx.device_code)) {
        ESP_LOGE(TAG, "invalid/empty deviceCode config");
        ui_set_input_enabled(false);
        ui_show_error("设备码未配置或格式错误\n请检查配置后重新烧录");
        return;
    }

    s_wav_buf = heap_caps_malloc(WAV_BUF_CAP, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!s_wav_buf) {
        ESP_LOGE(TAG, "PSRAM allocation failed");
        ui_set_input_enabled(false);
        ui_show_error("内存不足，请重启设备");
        return;
    }
    if (!tts_player_init()) {
        ui_set_input_enabled(false);
        ui_show_error("语音初始化失败，请重启设备");
        return;
    }
    if (xTaskCreate(button_task, "button", 3072, NULL, 5, NULL) != pdPASS) {
        ESP_LOGW(TAG, "button task create failed");
    }

    ui_show_boot("波波小伙伴", "正在连接网络…");
    wifi_init_sta();
    bool retry_hint_shown = false;
    while (!wifi_wait_connected(15000)) {
        if (!retry_hint_shown) {
            ui_show_boot("波波小伙伴", "正在连接网络…\n请检查 2.4G WiFi 配置");
            retry_hint_shown = true;
        }
        vTaskDelay(pdMS_TO_TICKS(1000));
    }
    sntp_sync();

    ui_show_boot("波波小伙伴", "正在注册设备…");
    int reg_rc = -1;
    while ((reg_rc = dev_report_online(&g_ctx)) != 0) {
        ESP_LOGW(TAG, "report/online failed rc=%d", reg_rc);
        ui_show_boot("波波小伙伴", reg_rc == 400 ? "设备信息有误，请检查配置" : "正在连接服务器…");
        vTaskDelay(pdMS_TO_TICKS(5000));
    }

    ui_show_boot("波波小伙伴", "正在同步配置…");
    while (true) {
        int flags = 0;
        int rc = pull_config_and_reconcile(&flags);
        if (rc == 0) {
            break;
        }
        if (rc == 404) {
            dev_report_online(&g_ctx);
        }
        vTaskDelay(pdMS_TO_TICKS(3000));
    }
    s_last_children_sig = children_signature();
    board_set_volume(g_ctx.volume);
    int64_t last_heartbeat = now_ms();

    while (true) {
        int change_flags = 0;
        periodic_network_tick(&last_heartbeat, &change_flags);
        if ((change_flags & 1) && s_rest_locked) {
            clear_rest_lock();
            ui_set_input_enabled(true);
            s_mode = MODE_UNBOUND;
            s_state = ST_IDLE;
        }
        if (s_rest_locked) {
            if (rest_should_unlock()) {
                ui_set_input_enabled(true);
                s_mode = MODE_SELECT;
                s_state = ST_IDLE;
            } else {
                s_mode = MODE_REST;
                s_state = ST_REST;
                vTaskDelay(pdMS_TO_TICKS(100));
                continue;
            }
        }
        if (!g_ctx.bound) {
            if (s_mode != MODE_UNBOUND || s_state != ST_UNBOUND || g_selected_child != -1) {
                s_mode = MODE_UNBOUND;
                s_state = ST_UNBOUND;
                g_selected_child = -1;
                g_ctx.session_id[0] = '\0';
                g_ctx.access_token[0] = '\0';
                g_ctx.current_profile_id[0] = '\0';
                g_ctx.display_name[0] = '\0';
                ui_set_input_enabled(false);
                ui_show_unbound(g_ctx.device_code);
            }
            vTaskDelay(pdMS_TO_TICKS(100));
            continue;
        }
        if (g_ctx.child_count <= 0) {
            if (s_mode != MODE_NO_CHILD || s_state != ST_NO_CHILDREN) {
                s_mode = MODE_NO_CHILD;
                s_state = ST_NO_CHILDREN;
                g_selected_child = -1;
                if (g_ctx.session_id[0]) {
                    dev_close_session(&g_ctx);
                }
                g_ctx.access_token[0] = '\0';
                g_ctx.current_profile_id[0] = '\0';
                g_ctx.display_name[0] = '\0';
                ui_set_input_enabled(false);
                ui_show_no_children();
            }
            vTaskDelay(pdMS_TO_TICKS(100));
            continue;
        }

        bool need_select = false;
        if (g_ctx.child_count == 1) {
            g_selected_child = 0;
        } else if (g_selected_child >= 0 && g_selected_child < g_ctx.child_count) {
            /* 已选孩子 */
        } else {
            need_select = true;
        }
        if (need_select) {
            uint32_t sig = children_signature();
            if (s_mode != MODE_SELECT || s_state != ST_SELECT_CHILD || s_rendered_children_sig != sig) {
                s_mode = MODE_SELECT;
                s_state = ST_SELECT_CHILD;
                ui_set_input_enabled(false);
                ui_show_children(g_ctx.children, g_ctx.child_count);
                s_rendered_children_sig = sig;
            }
            vTaskDelay(pdMS_TO_TICKS(50));
            continue;
        }
        int sel = g_selected_child;
        if (sel < 0 || sel >= g_ctx.child_count) {
            g_selected_child = -1;
            vTaskDelay(pdMS_TO_TICKS(50));
            continue;
        }
        char profile_id[48];
        snprintf(profile_id, sizeof(profile_id), "%s", g_ctx.children[sel].profile_id);

        if (!g_ctx.access_token[0] || strcmp(g_ctx.current_profile_id, profile_id) != 0) {
            if (g_ctx.session_id[0]) {
                dev_close_session(&g_ctx);
            }
            int rc = dev_open_session(&g_ctx, profile_id);
            if (rc != 0) {
                ESP_LOGW(TAG, "open session failed rc=%d", rc);
                ui_set_input_enabled(false);
                if (rc == 403) {
                    ui_show_boot("波波小伙伴", "家长端绑定或孩子档案已更新\n请让家长检查");
                } else if (rc == 400) {
                    ui_show_boot("波波小伙伴", "请家长先创建孩子档案");
                } else {
                    ui_show_boot("波波小伙伴", "连接服务器失败\n正在重试…");
                }
                if (rc == 403 || rc == 404 || rc == 400 || rc == 401) {
                    int flags = 0;
                    pull_config_and_reconcile(&flags);
                    if (s_rest_locked || (flags & 1)) {
                        g_selected_child = -1;
                        s_mode = MODE_UNBOUND;
                    }
                }
                vTaskDelay(pdMS_TO_TICKS(3000));
                continue;
            }
        }
        if (s_mode != MODE_ACTIVE) {
            s_mode = MODE_ACTIVE;
            s_state = ST_IDLE;
            ui_set_hug_mode(false);
            board_set_volume(g_ctx.volume);
            ui_set_input_enabled(true);
            ui_show_idle(g_ctx.display_name);
        }

        int64_t last_active = now_ms();
        bool leave_active = false;
        while (true) {
            if (s_rest_locked) {
                leave_active = true;
                break;
            }
            int flags = 0;
            periodic_network_tick(&last_heartbeat, &flags);
            if (flags & 1) {
                leave_active = true;
                g_selected_child = -1;
                s_mode = MODE_UNBOUND;
                s_state = ST_IDLE;
                break;
            }
            if (s_force_refresh) {
                s_force_refresh = false;
                int fflags = 0;
                int rc = pull_config_and_reconcile(&fflags);
                if (rc != 0 || (fflags & 1) || !g_ctx.access_token[0]) {
                    leave_active = true;
                    g_selected_child = -1;
                    s_mode = MODE_UNBOUND;
                    s_state = ST_IDLE;
                    break;
                }
                int ni = child_index(g_ctx.current_profile_id);
                if (ni < 0) {
                    leave_active = true;
                    g_selected_child = -1;
                    s_mode = MODE_UNBOUND;
                    s_state = ST_IDLE;
                    break;
                }
                g_selected_child = ni;
            }
            if (g_talk_down && !s_rest_locked) {
                last_active = now_ms();
                run_turn(profile_id);
                last_active = now_ms();
                if (s_rest_locked) {
                    leave_active = true;
                    break;
                }
                continue;
            }
            if (now_ms() - last_active > 120000) {
                /* 空闲 2 分钟：关闭会话并清除内存中的孩子身份（共享隐私） */
                if (g_ctx.session_id[0]) {
                    dev_close_session(&g_ctx);
                }
                g_ctx.access_token[0] = '\0';
                g_ctx.current_profile_id[0] = '\0';
                g_ctx.display_name[0] = '\0';
                g_selected_child = -1;
                s_mode = MODE_SELECT;
                leave_active = true;
                break;
            }
            vTaskDelay(pdMS_TO_TICKS(20));
        }
        if (leave_active && s_mode == MODE_ACTIVE) {
            s_mode = MODE_SELECT;
        }
    }
}
