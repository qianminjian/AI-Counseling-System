/**
 * toC 终端服务端客户端（doing/100 §4.4/§5.5，HW-006/HW-007）
 * 覆盖：report/online、report/renew（HMAC）、heartbeat/status、config/pull（children/preferences）、
 * dialogue/session（设备 token → 孩子 accessToken）、voice/analyze（multipart WAV）、
 * chat sessions/messages（SSE）、tts/synthesize（MP3）、sessions/close。
 *
 * 2026-12-20 修复：
 * - esp_http_client_perform 内部会消费响应体（必须用 event_handler 捕获；原实现 perform 后再
 *   read_response 为空）；二进制下载同样改为 event_handler 捕获。
 * - JSON 响应缓冲移出栈（静态 16KB），避免 TLS + 16KB 局部数组压垮任务栈。
 * - config/pull 401 自动 renew 重试；未绑定/解绑时清理孩子列表与孩子身份。
 * - 401 等 HTTP 状态码向调用方透传，供主状态机区分过期/禁用/未绑定。
 * - voice/analyze 的 labelEn 按 doing/100 §4.7 映射为 emotionTag（neutral/unknown→nervous）。
 * - SSE 使用 open/write/fetch_headers/read 流式读取，兼容半行与总时长上限。
 */
#include "device_client.h"
#include "protocol_utils.h"
#include "sse_parser.h"
#include "sdkconfig.h"
#include "esp_log.h"
#include "esp_err.h"
#include "esp_http_client.h"
#include "esp_crt_bundle.h"
#include "esp_heap_caps.h"
#include "esp_random.h"
#include "esp_timer.h"
#include "mbedtls/md.h"
#include "nvs.h"
#include "nvs_flash.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "cJSON.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

static const char *TAG = "dev_client";
static const char *NVS_NS = "term";
static const char *NVS_TOKEN = "dev_token";
static const char *NVS_SECRET = "dev_secret";

#define HTTP_TIMEOUT_MS 15000
#define SSE_TIMEOUT_MS 30000
#define SSE_TOTAL_TIMEOUT_MS 120000
#define RESP_CAP 16384

/* JSON 响应缓冲（PSRAM 分配，省出 16KB 内部 DRAM 给 WiFi/TLS/任务栈）：
 * 仅由主任务中的 JSON 接口串行使用（TTS 任务走二进制捕获，不触碰该缓冲）。 */
static char *s_resp = NULL;

/* ---------- NVS ---------- */
static void nvs_save_str(const char *key, const char *val) {
    nvs_handle_t h;
    if (nvs_open(NVS_NS, NVS_READWRITE, &h) != ESP_OK) {
        return;
    }
    if (val && val[0]) {
        nvs_set_str(h, key, val);
    } else {
        nvs_erase_key(h, key);
    }
    nvs_commit(h);
    nvs_close(h);
}

static void nvs_load_str(const char *key, char *out, size_t cap) {
    nvs_handle_t h;
    out[0] = '\0';
    if (nvs_open(NVS_NS, NVS_READONLY, &h) != ESP_OK) {
        return;
    }
    size_t len = cap;
    if (nvs_get_str(h, key, out, &len) != ESP_OK) {
        out[0] = '\0';
    }
    nvs_close(h);
}

static void save_credentials(term_ctx_t *ctx) {
    nvs_save_str(NVS_TOKEN, ctx->device_token);
    nvs_save_str(NVS_SECRET, ctx->device_secret);
}

void dev_client_init(term_ctx_t *ctx) {
    if (!s_resp) {
        s_resp = heap_caps_malloc(RESP_CAP, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
        if (!s_resp) {
            s_resp = heap_caps_malloc(RESP_CAP, MALLOC_CAP_8BIT);
        }
        if (!s_resp) {
            ESP_LOGE(TAG, "response buffer allocation failed");
        }
    }
    memset(ctx, 0, sizeof(*ctx));
    snprintf(ctx->device_code, sizeof(ctx->device_code), "%s", CONFIG_TERMINAL_DEVICE_CODE);
    snprintf(ctx->sn, sizeof(ctx->sn), "%s", CONFIG_TERMINAL_SN);
    nvs_load_str(NVS_TOKEN, ctx->device_token, sizeof(ctx->device_token));
    nvs_load_str(NVS_SECRET, ctx->device_secret, sizeof(ctx->device_secret));
    ctx->volume = 70;
    snprintf(ctx->voice_persona, sizeof(ctx->voice_persona), "xiaoxing");
    snprintf(ctx->emotion_tag, sizeof(ctx->emotion_tag), "nervous");
}

/* ---------- HTTP 基础 ---------- */
static void build_url(char *out, size_t cap, const char *path) {
    const char *base = CONFIG_TERMINAL_SERVER_URL;
    size_t blen = strlen(base);
    while (blen > 0 && base[blen - 1] == '/') {
        blen--;
    }
    snprintf(out, cap, "%.*s%s", (int)blen, base, path);
}

typedef struct {
    uint8_t *buf;
    size_t cap;
    size_t len;
    bool nul_terminate;
    bool overflow;
} http_capture_t;

static esp_err_t http_capture_event_handler(esp_http_client_event_t *evt) {
    if (evt->event_id != HTTP_EVENT_ON_DATA) {
        return ESP_OK;
    }
    http_capture_t *cap = (http_capture_t *)evt->user_data;
    if (!cap || !cap->buf || cap->cap == 0 || !evt->data || evt->data_len <= 0) {
        return ESP_OK;
    }
    size_t limit = cap->nul_terminate ? (cap->cap - 1) : cap->cap;
    size_t n = (size_t)evt->data_len;
    if (cap->len >= limit) {
        cap->overflow = true;
        return ESP_OK;
    }
    size_t remain = limit - cap->len;
    if (n > remain) {
        n = remain;
        cap->overflow = true;
    }
    memcpy(cap->buf + cap->len, evt->data, n);
    cap->len += n;
    return ESP_OK;
}

static void apply_common_http_config(esp_http_client_config_t *cfg,
                                     const char *url, int timeout_ms,
                                     http_capture_t *cap) {
    memset(cfg, 0, sizeof(*cfg));
    cfg->url = url;
    cfg->method = HTTP_METHOD_GET;
    cfg->timeout_ms = timeout_ms;
    cfg->crt_bundle_attach = esp_crt_bundle_attach;
    cfg->disable_auto_redirect = true;
    if (cap) {
        cfg->event_handler = http_capture_event_handler;
        cfg->user_data = cap;
    }
}

/** 通用请求：返回 HTTP 状态码（<0 网络错误），响应体写入 resp（event_handler 捕获） */
static int http_request(const char *method, const char *url, const char *content_type,
                        const char *bearer, const char *const *extra_headers, int extra_count,
                        const char *body, size_t body_len, char *resp, size_t resp_cap) {
    http_capture_t cap = {
        .buf = (uint8_t *)resp,
        .cap = resp_cap,
        .len = 0,
        .nul_terminate = true,
        .overflow = false,
    };
    if (resp && resp_cap > 0) {
        resp[0] = '\0';
    }
    esp_http_client_config_t cfg;
    apply_common_http_config(&cfg, url, HTTP_TIMEOUT_MS, &cap);
    cfg.method = (strcmp(method, "POST") == 0) ? HTTP_METHOD_POST : HTTP_METHOD_GET;
    esp_http_client_handle_t client = esp_http_client_init(&cfg);
    if (!client) {
        return -1;
    }
    if (content_type) {
        esp_http_client_set_header(client, "Content-Type", content_type);
    }
    if (bearer && bearer[0]) {
        char auth[1100];
        snprintf(auth, sizeof(auth), "Bearer %s", bearer);
        esp_http_client_set_header(client, "Authorization", auth);
    }
    for (int i = 0; i + 1 < extra_count; i += 2) {
        esp_http_client_set_header(client, extra_headers[i], extra_headers[i + 1]);
    }
    if (body && body_len > 0) {
        esp_http_client_set_post_field(client, body, (int)body_len);
    }
    esp_err_t err = esp_http_client_perform(client);
    int status = (err == ESP_OK) ? esp_http_client_get_status_code(client) : -1;
    if (resp && resp_cap > 0) {
        resp[cap.len] = '\0';
        if (cap.overflow) {
            ESP_LOGW(TAG, "HTTP 响应超过缓冲上限 %u，已截断", (unsigned)resp_cap);
        }
    }
    esp_http_client_cleanup(client);
    return status;
}

static int http_post_json(const char *path, const char *bearer, const char *body,
                          char *resp, size_t resp_cap) {
    char url[512];
    build_url(url, sizeof(url), path);
    return http_request("POST", url, "application/json", bearer, NULL, 0,
                        body, body ? strlen(body) : 0, resp, resp_cap);
}

/** 二进制下载（TTS MP3）：perform + event_handler 捕获，兼容 chunked 响应 */
static int http_post_binary(const char *path, const char *content_type, const char *bearer,
                            const char *extra_headers[], int extra_count,
                            const char *body, size_t body_len,
                            uint8_t *out_buf, size_t max_len, size_t *out_len) {
    char url[512];
    build_url(url, sizeof(url), path);
    http_capture_t cap = {
        .buf = out_buf,
        .cap = max_len,
        .len = 0,
        .nul_terminate = false,
        .overflow = false,
    };
    if (out_len) {
        *out_len = 0;
    }
    esp_http_client_config_t cfg;
    apply_common_http_config(&cfg, url, HTTP_TIMEOUT_MS, out_buf ? &cap : NULL);
    cfg.method = HTTP_METHOD_POST;
    esp_http_client_handle_t client = esp_http_client_init(&cfg);
    if (!client) {
        return -1;
    }
    esp_http_client_set_header(client, "Content-Type", content_type);
    if (bearer && bearer[0]) {
        char auth[1100];
        snprintf(auth, sizeof(auth), "Bearer %s", bearer);
        esp_http_client_set_header(client, "Authorization", auth);
    }
    for (int i = 0; i + 1 < extra_count; i += 2) {
        esp_http_client_set_header(client, extra_headers[i], extra_headers[i + 1]);
    }
    esp_http_client_set_post_field(client, body, (int)body_len);
    esp_err_t err = esp_http_client_perform(client);
    int status = (err == ESP_OK) ? esp_http_client_get_status_code(client) : -1;
    if (status == 200 && out_len) {
        if (cap.overflow) {
            ESP_LOGW(TAG, "TTS 音频超过缓冲上限 %u", (unsigned)max_len);
            *out_len = 0;
            status = -2;
        } else {
            *out_len = cap.len;
        }
    }
    esp_http_client_cleanup(client);
    return status;
}

/** 校验 ApiResponse.code == 0 并返回 root（调用方 cJSON_Delete）；失败返回 NULL */
static cJSON *parse_api_ok(const char *resp, int *out_code) {
    cJSON *root = cJSON_Parse(resp ? resp : "");
    if (!root) {
        if (out_code) *out_code = -1;
        return NULL;
    }
    cJSON *code = cJSON_GetObjectItem(root, "code");
    int c = cJSON_IsNumber(code) ? code->valueint : -1;
    if (out_code) *out_code = c;
    if (c != 0) {
        cJSON_Delete(root);
        return NULL;
    }
    return root;
}

static const char *json_str(cJSON *obj, const char *key) {
    if (!obj) {
        return NULL;
    }
    cJSON *item = cJSON_GetObjectItem(obj, key);
    return cJSON_IsString(item) ? item->valuestring : NULL;
}

static int http_status_or_neg1(int status) {
    return status > 0 ? status : -1;
}

/* ---------- 设备生命周期 ---------- */
static int apply_credentials_json(term_ctx_t *ctx, cJSON *data) {
    const char *tok = json_str(data, "deviceToken");
    const char *sec = json_str(data, "deviceSecret");
    if (tok) {
        snprintf(ctx->device_token, sizeof(ctx->device_token), "%s", tok);
    }
    if (sec) {
        snprintf(ctx->device_secret, sizeof(ctx->device_secret), "%s", sec);
    }
    save_credentials(ctx);
    const char *status = json_str(data, "status");
    if (status) {
        ctx->bound = (strcmp(status, "ONLINE_BOUND") == 0);
    }
    return 0;
}

int dev_report_online(term_ctx_t *ctx) {
    char body[512];
    snprintf(body, sizeof(body),
             "{\"deviceCode\":\"%s\",\"sn\":\"%s\",\"firmwareVersion\":\"%s\",\"serverUrl\":\"%s\"}",
             ctx->device_code, ctx->sn, CONFIG_TERMINAL_FW_VERSION, CONFIG_TERMINAL_SERVER_URL);
    char url[512];
    build_url(url, sizeof(url), "/api/v1/device/report/online");
    const char *hdr[2] = {"X-Device-Token", ctx->device_token};
    int status = http_request("POST", url, "application/json", NULL,
                              ctx->device_token[0] ? hdr : NULL, ctx->device_token[0] ? 2 : 0,
                              body, strlen(body), s_resp, RESP_CAP);
    if (status == 401 && ctx->device_token[0]) {
        if (dev_renew_credentials(ctx) == 0) {
            hdr[1] = ctx->device_token;
            status = http_request("POST", url, "application/json", NULL,
                                  hdr, 2, body, strlen(body), s_resp, RESP_CAP);
        }
    }
    if (status != 200) {
        ESP_LOGW(TAG, "report/online HTTP %d", status);
        return http_status_or_neg1(status);
    }
    int code = 0;
    cJSON *root = parse_api_ok(s_resp, &code);
    if (!root) {
        ESP_LOGW(TAG, "report/online code=%d", code);
        return code > 0 ? code : -1;
    }
    cJSON *data = cJSON_GetObjectItem(root, "data");
    int ret = data ? apply_credentials_json(ctx, data) : -1;
    cJSON_Delete(root);
    return ret;
}

static void hmac_sha256_hex(const char *key, const char *msg, char *out, size_t out_cap) {
    unsigned char mac[32];
    const mbedtls_md_info_t *md = mbedtls_md_info_from_type(MBEDTLS_MD_SHA256);
    if (!md || mbedtls_md_hmac(md, (const unsigned char *)key, strlen(key),
                               (const unsigned char *)msg, strlen(msg), mac) != 0) {
        out[0] = '\0';
        return;
    }
    size_t pos = 0;
    for (int i = 0; i < 32 && pos + 3 < out_cap; i++) {
        pos += (size_t)snprintf(out + pos, out_cap - pos, "%02x", mac[i]);
    }
}

int dev_renew_credentials(term_ctx_t *ctx) {
    if (!ctx->device_secret[0]) {
        return -1;
    }
    time_t now_sec = time(NULL);
    if (now_sec < 1700000000) {
        ESP_LOGW(TAG, "系统时间未同步（SNTP），设备续期签名可能失败");
    }
    char body[256];
    snprintf(body, sizeof(body), "{\"deviceCode\":\"%s\",\"sn\":\"%s\"}", ctx->device_code, ctx->sn);
    char ts[32];
    snprintf(ts, sizeof(ts), "%lld", (long long)now_sec * 1000LL);
    char nonce[32];
    snprintf(nonce, sizeof(nonce), "%08lx%08lx", (unsigned long)esp_random(), (unsigned long)esp_random());
    char msg[512];
    snprintf(msg, sizeof(msg), "%s|%s|%s", body, ts, nonce);
    char sig[80];
    hmac_sha256_hex(ctx->device_secret, msg, sig, sizeof(sig));
    if (!sig[0]) {
        return -1;
    }
    const char *hdr[] = {
        "X-Device-Timestamp", ts,
        "X-Device-Nonce", nonce,
        "X-Device-Signature", sig,
    };
    char url[512];
    build_url(url, sizeof(url), "/api/v1/device/report/renew");
    int status = http_request("POST", url, "application/json", NULL, hdr, 6,
                              body, strlen(body), s_resp, RESP_CAP);
    if (status != 200) {
        ESP_LOGW(TAG, "report/renew HTTP %d", status);
        return http_status_or_neg1(status);
    }
    int code = 0;
    cJSON *root = parse_api_ok(s_resp, &code);
    if (!root) {
        ESP_LOGW(TAG, "report/renew code=%d", code);
        return code > 0 ? code : -1;
    }
    cJSON *data = cJSON_GetObjectItem(root, "data");
    int ret = data ? apply_credentials_json(ctx, data) : -1;
    cJSON_Delete(root);
    return ret;
}

int dev_heartbeat(term_ctx_t *ctx) {
    char body[128];
    snprintf(body, sizeof(body), "{\"deviceCode\":\"%s\"}", ctx->device_code);
    int status = http_post_json("/api/v1/device/report/heartbeat", NULL, body, s_resp, RESP_CAP);
    if (status != 200) {
        return http_status_or_neg1(status);
    }
    int code = 0;
    cJSON *root = parse_api_ok(s_resp, &code);
    if (root) cJSON_Delete(root);
    return code == 0 ? 0 : (code > 0 ? code : -1);
}

int dev_report_status(term_ctx_t *ctx) {
    char body[256];
    snprintf(body, sizeof(body), "{\"deviceCode\":\"%s\",\"firmwareVersion\":\"%s\"}",
             ctx->device_code, CONFIG_TERMINAL_FW_VERSION);
    int status = http_post_json("/api/v1/device/report/status", NULL, body, s_resp, RESP_CAP);
    if (status != 200) {
        return http_status_or_neg1(status);
    }
    int code = 0;
    cJSON *root = parse_api_ok(s_resp, &code);
    if (root) cJSON_Delete(root);
    return code == 0 ? 0 : (code > 0 ? code : -1);
}

static void clear_family_state(term_ctx_t *ctx) {
    ctx->bound = false;
    ctx->child_count = 0;
    ctx->default_profile_id[0] = '\0';
    ctx->access_token[0] = '\0';
    ctx->session_id[0] = '\0';
    ctx->current_profile_id[0] = '\0';
    ctx->display_name[0] = '\0';
}

int dev_config_pull(term_ctx_t *ctx) {
    char body[128];
    snprintf(body, sizeof(body), "{\"deviceCode\":\"%s\"}", ctx->device_code);
    char url[512];
    build_url(url, sizeof(url), "/api/v1/device/config/pull");
    const char *hdr[2] = {"X-Device-Token", ctx->device_token};
    int status = -1;
    for (int attempt = 0; attempt < 2; attempt++) {
        status = http_request("POST", url, "application/json", NULL,
                              ctx->device_token[0] ? hdr : NULL, ctx->device_token[0] ? 2 : 0,
                              body, strlen(body), s_resp, RESP_CAP);
        if (status == 401 && attempt == 0 && ctx->device_token[0]) {
            if (dev_renew_credentials(ctx) == 0) {
                hdr[1] = ctx->device_token;
                continue;
            }
        }
        break;
    }
    if (status != 200) {
        ESP_LOGW(TAG, "config/pull HTTP %d", status);
        return http_status_or_neg1(status);
    }
    int code = 0;
    cJSON *root = parse_api_ok(s_resp, &code);
    if (!root) {
        return code > 0 ? code : -1;
    }
    cJSON *data = cJSON_GetObjectItem(root, "data");
    if (!data) {
        cJSON_Delete(root);
        return -1;
    }
    bool prefs_seen = false;
    cJSON *prefs = cJSON_GetObjectItem(data, "preferences");
    if (cJSON_IsObject(prefs)) {
        prefs_seen = true;
        cJSON *vol = cJSON_GetObjectItem(prefs, "volume");
        if (cJSON_IsNumber(vol) && vol->valueint >= 0 && vol->valueint <= 100) {
            ctx->volume = vol->valueint;
        }
        const char *vp = json_str(prefs, "voicePersona");
        if (vp && vp[0]) {
            snprintf(ctx->voice_persona, sizeof(ctx->voice_persona), "%s", vp);
        }
    }
    if (!prefs_seen) {
        ctx->volume = 70;
        snprintf(ctx->voice_persona, sizeof(ctx->voice_persona), "xiaoxing");
    }
    cJSON *children = cJSON_GetObjectItem(data, "children");
    if (cJSON_IsArray(children)) {
        ctx->child_count = 0;
        cJSON *item = NULL;
        cJSON_ArrayForEach(item, children) {
            if (ctx->child_count >= TERM_MAX_CHILDREN) {
                break;
            }
            const char *pid = json_str(item, "profileId");
            const char *nick = json_str(item, "nickname");
            if (!pid || !pid[0]) {
                continue;
            }
            snprintf(ctx->children[ctx->child_count].profile_id,
                     sizeof(ctx->children[0].profile_id), "%s", pid);
            snprintf(ctx->children[ctx->child_count].nickname,
                     sizeof(ctx->children[0].nickname), "%s", nick ? nick : "");
            ctx->child_count++;
        }
        ctx->bound = true;
        ctx->default_profile_id[0] = '\0';
        const char *def = json_str(data, "defaultProfileId");
        if (def && def[0]) {
            snprintf(ctx->default_profile_id, sizeof(ctx->default_profile_id), "%s", def);
        }
    } else {
        /* 未绑定 / 已解绑 / 隐私删除：清空家庭态，避免旧孩子与旧 token 残留 */
        clear_family_state(ctx);
    }
    cJSON_Delete(root);
    return 0;
}

int dev_open_session(term_ctx_t *ctx, const char *profile_id) {
    if (!ctx->device_token[0]) {
        return -1;
    }
    char body[512];
    if (profile_id && profile_id[0]) {
        snprintf(body, sizeof(body),
                 "{\"deviceCode\":\"%s\",\"profileId\":\"%s\"}", ctx->device_code, profile_id);
    } else {
        snprintf(body, sizeof(body), "{\"deviceCode\":\"%s\"}", ctx->device_code);
    }
    char url[512];
    build_url(url, sizeof(url), "/api/v1/device/dialogue/session");
    const char *hdr[2] = {"X-Device-Token", ctx->device_token};
    int status = -1;
    for (int attempt = 0; attempt < 2; attempt++) {
        status = http_request("POST", url, "application/json", NULL, hdr, 2,
                              body, strlen(body), s_resp, RESP_CAP);
        if (status == 401 && attempt == 0) {
            if (dev_renew_credentials(ctx) == 0) {
                hdr[1] = ctx->device_token;
                continue;
            }
        }
        break;
    }
    if (status != 200) {
        ESP_LOGW(TAG, "dialogue/session HTTP %d", status);
        return http_status_or_neg1(status);
    }
    int code = 0;
    cJSON *root = parse_api_ok(s_resp, &code);
    if (!root) {
        return code > 0 ? code : -1;
    }
    cJSON *data = cJSON_GetObjectItem(root, "data");
    const char *tok = data ? json_str(data, "accessToken") : NULL;
    const char *name = data ? json_str(data, "displayName") : NULL;
    cJSON *profile = data ? cJSON_GetObjectItem(data, "profile") : NULL;
    const char *pid = json_str(profile, "profileId");
    if (!pid && profile_id && profile_id[0]) {
        pid = profile_id;
    }
    if (!tok || !tok[0]) {
        cJSON_Delete(root);
        return -1;
    }
    /* 切换孩子时先关闭旧会话，避免遗留未关闭会话；同一孩子续期保留当前会话上下文 */
    if (ctx->session_id[0] && (!pid || strcmp(ctx->current_profile_id, pid) != 0)) {
        dev_close_session(ctx);
    }
    snprintf(ctx->access_token, sizeof(ctx->access_token), "%s", tok);
    if (name) {
        snprintf(ctx->display_name, sizeof(ctx->display_name), "%s", name);
    }
    if (pid) {
        snprintf(ctx->current_profile_id, sizeof(ctx->current_profile_id), "%s", pid);
    }
    cJSON_Delete(root);
    return 0;
}

/* ---------- 对话链路 ---------- */
int dev_voice_analyze(term_ctx_t *ctx, const uint8_t *wav, size_t wav_len,
                      char *out_text, size_t text_len,
                      char *out_emotion, size_t emotion_len,
                      double *out_conf) {
    if (out_text && text_len > 0) out_text[0] = '\0';
    if (out_emotion && emotion_len > 0) snprintf(out_emotion, emotion_len, "neutral");
    if (out_conf) *out_conf = 0.0;
    const char *boundary = "----BoBoBoundary7MA4YWxkTrZu0gW";
    char part_head[512];
    int head_len = snprintf(part_head, sizeof(part_head),
        "--%s\r\nContent-Disposition: form-data; name=\"file\"; filename=\"audio.wav\"\r\n"
        "Content-Type: audio/wav\r\n\r\n", boundary);
    char part_tail[128];
    int tail_len = snprintf(part_tail, sizeof(part_tail), "\r\n--%s--\r\n", boundary);
    if (head_len <= 0 || tail_len <= 0) {
        return -1;
    }
    size_t total = (size_t)head_len + wav_len + (size_t)tail_len;
    char *body = heap_caps_malloc(total, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!body) {
        return -1;
    }
    memcpy(body, part_head, (size_t)head_len);
    memcpy(body + head_len, wav, wav_len);
    memcpy(body + head_len + wav_len, part_tail, (size_t)tail_len);
    char content_type[128];
    snprintf(content_type, sizeof(content_type), "multipart/form-data; boundary=%s", boundary);
    char url[512];
    build_url(url, sizeof(url), "/api/v1/voice/analyze");
    int status = http_request("POST", url, content_type, ctx->access_token, NULL, 0,
                              body, total, s_resp, RESP_CAP);
    heap_caps_free(body);
    if (status != 200) {
        ESP_LOGW(TAG, "voice/analyze HTTP %d", status);
        return http_status_or_neg1(status);
    }
    int code = 0;
    cJSON *root = parse_api_ok(s_resp, &code);
    if (!root) {
        return code > 0 ? code : -1;
    }
    cJSON *data = cJSON_GetObjectItem(root, "data");
    if (data) {
        const char *text = json_str(data, "text");
        if (out_text && text_len > 0) {
            snprintf(out_text, text_len, "%s", text ? text : "");
        }
        cJSON *emotion = cJSON_GetObjectItem(data, "emotion");
        if (emotion) {
            const char *label_en = json_str(emotion, "labelEn");
            cJSON *conf = cJSON_GetObjectItem(emotion, "confidence");
            if (out_emotion && emotion_len > 0) {
                snprintf(out_emotion, emotion_len, "%s", label_en ? label_en : "neutral");
            }
            if (out_conf) {
                *out_conf = cJSON_IsNumber(conf) ? conf->valuedouble : 0.0;
            }
        }
    }
    cJSON_Delete(root);
    return 0;
}

int dev_create_session(term_ctx_t *ctx, const char *emotion_label) {
    const char *tag = protocol_emotion_tag_from_label(emotion_label);
    char body[160];
    snprintf(body, sizeof(body), "{\"emotionTag\":\"%s\",\"channel\":\"device\"}", tag);
    int status = http_post_json("/api/v1/chat/sessions", ctx->access_token, body, s_resp, RESP_CAP);
    if (status != 200) {
        return http_status_or_neg1(status);
    }
    int code = 0;
    cJSON *root = parse_api_ok(s_resp, &code);
    if (!root) {
        return code > 0 ? code : -1;
    }
    cJSON *data = cJSON_GetObjectItem(root, "data");
    const char *sid = json_str(data, "sessionId");
    bool ok = sid && sid[0];
    if (ok) {
        snprintf(ctx->session_id, sizeof(ctx->session_id), "%s", sid);
        snprintf(ctx->emotion_tag, sizeof(ctx->emotion_tag), "%s", tag);
    }
    cJSON_Delete(root);
    return ok ? 0 : -1;
}

typedef struct {
    sse_event_cb_t cb;
    void *user;
} sse_bridge_t;

static void sse_event_adapter(const char *data, void *user) {
    sse_bridge_t *bridge = (sse_bridge_t *)user;
    if (!bridge || !bridge->cb) {
        return;
    }
    cJSON *ev = cJSON_Parse(data);
    if (!ev) {
        return;
    }
    const char *type = json_str(ev, "type");
    const char *content = json_str(ev, "content");
    int risk_level = 0;
    cJSON *meta = cJSON_GetObjectItem(ev, "metadata");
    if (meta) {
        cJSON *rl = cJSON_GetObjectItem(meta, "riskLevel");
        if (cJSON_IsNumber(rl)) risk_level = rl->valueint;
    }
    if (type) {
        bridge->cb(type, content ? content : "", risk_level, bridge->user);
    }
    cJSON_Delete(ev);
}

int dev_send_message_sse(term_ctx_t *ctx, const char *content,
                         const char *voice_emotion, double voice_conf,
                         sse_event_cb_t cb, void *user,
                         const volatile bool *abort_flag) {
    if (!ctx->session_id[0] || !ctx->access_token[0]) {
        return -1;
    }
    cJSON *root = cJSON_CreateObject();
    if (!root) {
        return -1;
    }
    cJSON_AddStringToObject(root, "content", content ? content : "");
    cJSON_AddStringToObject(root, "inputMode", "voice");
    cJSON_AddBoolToObject(root, "ttsMuted", 0);
    if (voice_emotion && voice_emotion[0] && voice_conf > 0.6) {
        cJSON_AddStringToObject(root, "voiceEmotion", voice_emotion);
        cJSON_AddNumberToObject(root, "voiceEmotionConfidence", voice_conf);
    }
    char *body = cJSON_PrintUnformatted(root);
    cJSON_Delete(root);
    if (!body) {
        return -1;
    }
    char url[512];
    char path[128];
    snprintf(path, sizeof(path), "/api/v1/chat/sessions/%s/messages", ctx->session_id);
    build_url(url, sizeof(url), path);
    esp_http_client_config_t cfg;
    apply_common_http_config(&cfg, url, SSE_TIMEOUT_MS, NULL);
    cfg.method = HTTP_METHOD_POST;
    esp_http_client_handle_t client = esp_http_client_init(&cfg);
    if (!client) {
        free(body);
        return -1;
    }
    char auth[1100];
    snprintf(auth, sizeof(auth), "Bearer %s", ctx->access_token);
    esp_http_client_set_header(client, "Content-Type", "application/json");
    esp_http_client_set_header(client, "Accept", "text/event-stream");
    esp_http_client_set_header(client, "Authorization", auth);
    size_t body_len = strlen(body);
    esp_err_t err = esp_http_client_open(client, (int)body_len);
    if (err == ESP_OK) {
        size_t written = 0;
        while (written < body_len) {
            int w = esp_http_client_write(client, body + written, (int)(body_len - written));
            if (w <= 0) {
                err = ESP_FAIL;
                break;
            }
            written += (size_t)w;
        }
    }
    free(body);
    int status = -1;
    if (err == ESP_OK) {
        int64_t hdr = esp_http_client_fetch_headers(client);
        if (hdr < 0) {
            err = ESP_FAIL;
        }
        status = esp_http_client_get_status_code(client);
    }
    if (err != ESP_OK || status != 200) {
        if (status > 0) {
            ESP_LOGW(TAG, "chat SSE HTTP %d", status);
        } else {
            ESP_LOGW(TAG, "chat SSE open failed (%s)", esp_err_to_name(err));
        }
        esp_http_client_close(client);
        esp_http_client_cleanup(client);
        return status > 0 ? status : -1;
    }
    sse_parser_t *parser = heap_caps_calloc(1, sizeof(*parser), MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!parser) {
        parser = calloc(1, sizeof(*parser));
    }
    if (!parser) {
        esp_http_client_close(client);
        esp_http_client_cleanup(client);
        return -1;
    }
    sse_bridge_t bridge = {.cb = cb, .user = user};
    sse_parser_init(parser, sse_event_adapter, &bridge);
    char chunk[1024];
    int ret = 0;
    int64_t deadline = esp_timer_get_time() / 1000 + SSE_TOTAL_TIMEOUT_MS;
    while (true) {
        if (abort_flag && *abort_flag) {
            ret = 0;
            break;
        }
        if (esp_timer_get_time() / 1000 > deadline) {
            ESP_LOGW(TAG, "chat SSE total timeout");
            ret = -1;
            break;
        }
        int r = esp_http_client_read(client, chunk, sizeof(chunk));
        if (r > 0) {
            sse_parser_feed(parser, chunk, (size_t)r);
        } else if (r == 0) {
            sse_parser_finish(parser);
            break;
        } else {
            if (!(abort_flag && *abort_flag)) {
                ESP_LOGW(TAG, "chat SSE read failed/read timeout (%d)", r);
                ret = -1;
            }
            break;
        }
    }
    free(parser);
    esp_http_client_close(client);
    esp_http_client_cleanup(client);
    return ret;
}

int dev_tts_synthesize(term_ctx_t *ctx, const char *text, const char *emotion,
                       uint8_t *out_buf, size_t max_len, size_t *out_len) {
    cJSON *root = cJSON_CreateObject();
    if (!root) {
        return -1;
    }
    cJSON_AddStringToObject(root, "text", text ? text : "");
    cJSON_AddStringToObject(root, "emotion", (emotion && emotion[0]) ? emotion : "neutral");
    if (ctx->voice_persona[0]) {
        cJSON_AddStringToObject(root, "persona", ctx->voice_persona);
    }
    char *body = cJSON_PrintUnformatted(root);
    cJSON_Delete(root);
    if (!body) {
        return -1;
    }
    int status = http_post_binary("/api/v1/tts/synthesize", "application/json",
                                  ctx->access_token, NULL, 0,
                                  body, strlen(body), out_buf, max_len, out_len);
    free(body);
    if (status == 204) {
        if (out_len) *out_len = 0;
        return 0;
    }
    if (status == 200) {
        return 0;
    }
    if (status != -2) {
        ESP_LOGW(TAG, "tts/synthesize HTTP %d", status);
    }
    return http_status_or_neg1(status);
}

void dev_close_session(term_ctx_t *ctx) {
    if (!ctx->session_id[0]) {
        return;
    }
    char path[160];
    snprintf(path, sizeof(path), "/api/v1/sessions/%s/close", ctx->session_id);
    http_post_json(path, ctx->access_token, "{}", s_resp, RESP_CAP);
    ctx->session_id[0] = '\0';
}
