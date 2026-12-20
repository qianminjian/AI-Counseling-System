#include "tts_player.h"
#include "app.h"
#include "board.h"
#include "device_client.h"

#include "esp_log.h"
#include "esp_heap_caps.h"
#include "esp_timer.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "freertos/event_groups.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static const char *TAG = "tts_player";

#define TTS_QUEUE_LEN 24
#define TTS_BUF_CAP (1024 * 1024)
#define PLAYBACK_IDLE_BIT BIT0

typedef struct {
    char *text;
    char emotion[24];
    uint32_t turn_seq;
} tts_item_t;

static QueueHandle_t s_queue = NULL;
static EventGroupHandle_t s_events = NULL;
static uint8_t *s_audio_buf = NULL;
static volatile bool s_abort = false;
static volatile uint32_t s_turn_seq = 0;
static volatile int s_pending = 0;

static int64_t now_ms(void) {
    return esp_timer_get_time() / 1000;
}

static void free_item(tts_item_t *item) {
    if (!item) return;
    if (item->text) {
        heap_caps_free(item->text);
    }
    free(item);
}

static void mark_idle_if_empty(void) {
    int remaining = __atomic_sub_fetch(&s_pending, 1, __ATOMIC_SEQ_CST);
    if (remaining <= 0) {
        __atomic_store_n(&s_pending, 0, __ATOMIC_SEQ_CST);
        if (s_events) {
            xEventGroupSetBits(s_events, PLAYBACK_IDLE_BIT);
        }
    }
}

static void tts_speaker_task(void *arg) {
    (void)arg;
    while (true) {
        tts_item_t *item = NULL;
        if (xQueueReceive(s_queue, &item, portMAX_DELAY) != pdTRUE || !item) {
            continue;
        }
        bool valid = !s_abort && item->turn_seq == s_turn_seq;
        if (valid) {
            size_t mp3_len = 0;
            for (int attempt = 0; attempt < 2 && valid; attempt++) {
                if (s_abort || item->turn_seq != s_turn_seq) {
                    valid = false;
                    break;
                }
                mp3_len = 0;
                int rc = dev_tts_synthesize(&g_ctx, item->text, item->emotion,
                                            s_audio_buf, TTS_BUF_CAP, &mp3_len);
                if (rc == 0) {
                    if (mp3_len > 0) {
                        audio_play_mp3(s_audio_buf, mp3_len, &s_abort);
                    }
                    break; /* 204 静默或播放完成均视为完成 */
                }
                if (s_abort || item->turn_seq != s_turn_seq) {
                    valid = false;
                    break;
                }
                if (attempt == 0) {
                    vTaskDelay(pdMS_TO_TICKS(200));
                }
            }
        }
        free_item(item);
        mark_idle_if_empty();
    }
}

bool tts_player_init(void) {
    if (s_queue && s_events && s_audio_buf) {
        return true;
    }
    s_audio_buf = heap_caps_malloc(TTS_BUF_CAP, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!s_audio_buf) {
        ESP_LOGE(TAG, "TTS buffer allocation failed");
        return false;
    }
    s_events = xEventGroupCreate();
    s_queue = xQueueCreate(TTS_QUEUE_LEN, sizeof(tts_item_t *));
    if (!s_events || !s_queue) {
        ESP_LOGE(TAG, "TTS queue/event allocation failed");
        return false;
    }
    s_pending = 0;
    s_abort = false;
    xEventGroupSetBits(s_events, PLAYBACK_IDLE_BIT);
    BaseType_t ok = xTaskCreate(tts_speaker_task, "tts_speaker", 16384, NULL, 4, NULL);
    if (ok != pdPASS) {
        ESP_LOGE(TAG, "tts speaker task create failed");
        return false;
    }
    return true;
}

uint32_t tts_player_begin_turn(void) {
    uint32_t next = __atomic_add_fetch(&s_turn_seq, 1, __ATOMIC_SEQ_CST);
    s_abort = false;
    return next;
}

void tts_player_set_abort(bool abort) {
    s_abort = abort;
}

bool tts_player_aborted(void) {
    return s_abort;
}

const volatile bool *tts_player_abort_ptr(void) {
    return &s_abort;
}

bool tts_player_enqueue(const char *text, const char *emotion, uint32_t turn_seq) {
    if (!text || !text[0] || !s_queue) {
        return false;
    }
    if (s_abort || turn_seq != s_turn_seq) {
        return false;
    }
    size_t n = strlen(text);
    tts_item_t *item = calloc(1, sizeof(*item));
    if (!item) {
        return false;
    }
    item->text = heap_caps_malloc(n + 1, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!item->text) {
        free(item);
        return false;
    }
    memcpy(item->text, text, n + 1);
    snprintf(item->emotion, sizeof(item->emotion), "%s",
             (emotion && emotion[0]) ? emotion : "neutral");
    item->turn_seq = turn_seq;
    __atomic_add_fetch(&s_pending, 1, __ATOMIC_SEQ_CST);
    if (s_events) {
        xEventGroupClearBits(s_events, PLAYBACK_IDLE_BIT);
    }
    if (xQueueSend(s_queue, &item, pdMS_TO_TICKS(200)) != pdTRUE) {
        ESP_LOGW(TAG, "TTS queue full, sentence dropped (len=%u)", (unsigned)n);
        free_item(item);
        mark_idle_if_empty();
        return false;
    }
    return true;
}

bool tts_player_wait_idle(uint32_t timeout_ms, bool stop_on_abort) {
    int64_t end = now_ms() + (int64_t)timeout_ms;
    while (__atomic_load_n(&s_pending, __ATOMIC_SEQ_CST) > 0) {
        if (stop_on_abort && s_abort) {
            return false;
        }
        int64_t remain = end - now_ms();
        if (remain <= 0) {
            return false;
        }
        uint32_t slice = remain > 100 ? 100 : (uint32_t)remain;
        EventBits_t bits = xEventGroupWaitBits(s_events, PLAYBACK_IDLE_BIT, pdTRUE, pdFALSE,
                                               pdMS_TO_TICKS(slice));
        if ((bits & PLAYBACK_IDLE_BIT) &&
            __atomic_load_n(&s_pending, __ATOMIC_SEQ_CST) <= 0) {
            return true;
        }
    }
    return true;
}
