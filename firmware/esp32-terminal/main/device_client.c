/**
 * toC 终端服务端客户端（doing/100 §4.4/§5.5，TD-008）
 * 覆盖：report/online、report/renew（HMAC）、heartbeat/status、config/pull（children/preferences）、
 * dialogue/session（设备 token → 孩子 accessToken）、voice/analyze（multipart WAV）、
 * chat sessions/messages（SSE）、tts/synthesize（MP3）、sessions/close。
 */
#include "device_client.h"
#include "sse_parser.h"
#include "sdkconfig.h"
#include "esp_log.h"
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
#include <strings.h>
#include <time.h>

static const char *TAG = "dev_client";
static const char *NVS_NS = "term";
static const char *NVS_TOKEN = "dev_token";
static const char *NVS_SECRET = "dev_secret";

#define HTTP_TIMEOUT_MS 15000
#define RESP_CAP 16384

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

/** 通用请求：返回 HTTP 状态码（<0 网络错误），响应体写入 resp */
static int http_request(const char *method, const char *url, const char *content_type,
                        const char *bearer, const char *const *extra_headers, int extra_count,
                        const char *body, size_t body_len, char *resp, size_t resp_cap) {
    esp_http_client_config_t cfg = {
        .url = url,
        .method = (strcmp(method, "POST") == 0) ? HTTP_METHOD_POST : HTTP_METHOD_GET,
        .timeout_ms = HTTP_TIMEOUT_MS,
        .crt_bundle_attach = esp_crt_bundle_attach,
        .disable_auto_redirect = true,
    };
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
        size_t total = 0;
        if (err == ESP_OK) {
            int content_length = esp_http_client_get_content_length(client);
            if (content_length > 0 && content_length < (int)resp_cap) {
                int r = esp_http_client_read_response(client, resp, content_length);
                if (r > 0) {
                    total = (size_t)r;
                }
            } else {
                /* 无 content-length（chunked）或超长：循环读取到上限 */
                int r = esp_http_client_read_response(client, resp, (int)resp_cap - 1);
                if (r > 0) {
                    total = (size_t)r;
                }
            }
            resp[total] = '\0';
        } else {
            resp[0] = '\0';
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

static int http_post_binary(const char *path, const char *content_type, const char *bearer,
                            const char *extra_headers[], int extra_count,
                            const char *body, size_t body_len,
                            uint8_t *out_buf, size_t max_len, size_t *out_len) {
    char url[512];
    build_url(url, sizeof(url), path);
    esp_http_client_config_t cfg = {
        .url = url,
        .method = HTTP_METHOD_POST,
        .timeout_ms = HTTP_TIMEOUT_MS,
        .crt_bundle_attach = esp_crt_bundle_attach,
    };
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
    size_t total = 0;
    if (err == ESP_OK && (status == 200) && out_buf && max_len > 0) {
        while (total < max_len) {
            int r = esp_http_client_read(client, (char *)out_buf + total, (int)(max_len - total));
            if (r <= 0) {
                break;
            }
            total += (size_t)r;
        }
    }
    if (out_len) {
        *out_len = total;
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
    cJSON *item = cJSON_GetObjectItem(obj, key);
    return cJSON_IsString(item) ? item->valuestring : NULL;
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
    char resp[RESP_CAP];
    const char *hdr[2] = {"X-Device-Token", ctx->device_token};
    char url[512];
    build_url(url, sizeof(url), "/api/v1/device/report/online");
    int status = http_request("POST", url, "application/json", NULL,
                              ctx->device_token[0] ? hdr : NULL, ctx->device_token[0] ? 2 : 0,
                              body, strlen(body), resp, sizeof(resp));
    if (status == 401 && ctx->device_token[0]) {
        if (dev_renew_credentials(ctx) == 0) {
            hdr[1] = ctx->device_token;
            status = http_request("POST", url, "application/json", NULL,
                                  hdr, 2, body, strlen(body), resp, sizeof(resp));
        }
    }
    if (status != 200) {
        ESP_LOGW(TAG, "report/online HTTP %d", status);
        return -1;
    }
    int code = 0;
    cJSON *root = parse_api_ok(resp, &code);
    if (!root) {
        ESP_LOGW(TAG, "report/online code=%d", code);
        return code ? code : -1;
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
    char body[256];
    snprintf(body, sizeof(body), "{\"deviceCode\":\"%s\",\"sn\":\"%s\"}", ctx->device_code, ctx->sn);
    char ts[32];
    snprintf(ts, sizeof(ts), "%lld", (long long)time(NULL) * 1000LL);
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
    char resp[RESP_CAP];
    char url[512];
    build_url(url, sizeof(url), "/api/v1/device/report/renew");
    int status = http_request("POST", url, "application/json", NULL, hdr, 6,
                              body, strlen(body), resp, sizeof(resp));
    if (status != 200) {
        ESP_LOGW(TAG, "report/renew HTTP %d", status);
        return -1;
    }
    int code = 0;
    cJSON *root = parse_api_ok(resp, &code);
    if (!root) {
        ESP_LOGW(TAG, "report/renew code=%d", code);
        return code ? code : -1;
    }
    cJSON *data = cJSON_GetObjectItem(root, "data");
    int ret = data ? apply_credentials_json(ctx, data) : -1;
    cJSON_Delete(root);
    return ret;
}

int dev_heartbeat(term_ctx_t *ctx) {
    char body[128];
    snprintf(body, sizeof(body), "{\"deviceCode\":\"%s\"}", ctx->device_code);
    char resp[RESP_CAP];
    int status = http_post_json("/api/v1/device/report/heartbeat", NULL, body, resp, sizeof(resp));
    if (status != 200) {
        return -1;
    }
    int code = 0;
    cJSON *root = parse_api_ok(resp, &code);
    if (root) cJSON_Delete(root);
    return code == 0 ? 0 : code;
}

int dev_report_status(term_ctx_t *ctx) {
    char body[256];
    snprintf(body, sizeof(body), "{\"deviceCode\":\"%s\",\"firmwareVersion\":\"%s\"}",
             ctx->device_code, CONFIG_TERMINAL_FW_VERSION);
    char resp[RESP_CAP];
    int status = http_post_json("/api/v1/device/report/status", NULL, body, resp, sizeof(resp));
    if (status != 200) {
        return -1;
    }
    int code = 0;
    cJSON *root = parse_api_ok(resp, &code);
    if (root) cJSON_Delete(root);
    return code == 0 ? 0 : code;
}

int dev_config_pull(term_ctx_t *ctx) {
    char body[128];
    snprintf(body, sizeof(body), "{\"deviceCode\":\"%s\"}", ctx->device_code);
    char resp[RESP_CAP];
    const char *hdr[2] = {"X-Device-Token", ctx->device_token};
    char url[512];
    build_url(url, sizeof(url), "/api/v1/device/config/pull");
    int status = http_request("POST", url, "application/json", NULL,
                              ctx->device_token[0] ? hdr : NULL, ctx->device_token[0] ? 2 : 0,
                              body, strlen(body), resp, sizeof(resp));
    if (status != 200) {
        ESP_LOGW(TAG, "config/pull HTTP %d", status);
        return -1;
    }
    int code = 0;
    cJSON *root = parse_api_ok(resp, &code);
    if (!root) {
        return code ? code : -1;
    }
    cJSON *data = cJSON_GetObjectItem(root, "data");
    if (data) {
        cJSON *prefs = cJSON_GetObjectItem(data, "preferences");
        if (cJSON_IsObject(prefs)) {
            cJSON *vol = cJSON_GetObjectItem(prefs, "volume");
            if (cJSON_IsNumber(vol) && vol->valueint >= 0 && vol->valueint <= 100) {
                ctx->volume = vol->valueint;
            }
            const char *vp = json_str(prefs, "voicePersona");
            if (vp && vp[0]) {
                snprintf(ctx->voice_persona, sizeof(ctx->voice_persona), "%s", vp);
            }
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
                if (!pid || !json_str(item, "nickname")) {
                    continue;
                }
                snprintf(ctx->children[ctx->child_count].profile_id,
                         sizeof(ctx->children[0].profile_id), "%s", pid);
                snprintf(ctx->children[ctx->child_count].nickname,
                         sizeof(ctx->children[0].nickname), "%s", nick ? nick : "");
                ctx->child_count++;
            }
            ctx->bound = true;
        }
        const char *def = json_str(data, "defaultProfileId");
        if (def && def[0]) {
            snprintf(ctx->default_profile_id, sizeof(ctx->default_profile_id), "%s", def);
        }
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
    char resp[RESP_CAP];
    const char *hdr[2] = {"X-Device-Token", ctx->device_token};
    char url[512];
    build_url(url, sizeof(url), "/api/v1/device/dialogue/session");
    int status = http_request("POST", url, "application/json", NULL, hdr, 2,
                              body, strlen(body), resp, sizeof(resp));
    if (status == 401) {
        if (dev_renew_credentials(ctx) == 0) {
            hdr[1] = ctx->device_token;
            status = http_request("POST", url, "application/json", NULL, hdr, 2,
                                  body, strlen(body), resp, sizeof(resp));
        }
    }
    if (status != 200) {
        ESP_LOGW(TAG, "dialogue/session HTTP %d", status);
        return -1;
    }
    int code = 0;
    cJSON *root = parse_api_ok(resp, &code);
    if (!root) {
        return code ? code : -1;
    }
    cJSON *data = cJSON_GetObjectItem(root, "data");
    if (data) {
        const char *tok = json_str(data, "accessToken");
        const char *name = json_str(data, "displayName");
        if (tok) snprintf(ctx->access_token, sizeof(ctx->access_token), "%s", tok);
        if (name) snprintf(ctx->display_name, sizeof(ctx->display_name), "%s", name);
        cJSON *profile = cJSON_GetObjectItem(data, "profile");
        const char *pid = profile ? json_str(profile, "profileId") : NULL;
        if (pid) snprintf(ctx->current_profile_id, sizeof(ctx->current_profile_id), "%s", pid);
        ctx->session_id[0] = '\0';
    }
    cJSON_Delete(root);
    return (ctx->access_token[0]) ? 0 : -1;
}

/* ---------- 对话链路 ---------- */
int dev_voice_analyze(term_ctx_t *ctx, const uint8_t *wav, size_t wav_len,
                      char *out_text, size_t text_len,
                      char *out_emotion, size_t emotion_len,
                      double *out_conf) {
    const char *boundary = "----BoBoBoundary7MA4YWxkTrZu0gW";
    char part_head[512];
    int head_len = snprintf(part_head, sizeof(part_head),
        "--%s\r\nContent-Disposition: form-data; name=\"file\"; filename=\"audio.wav\"\r\n"
        "Content-Type: audio/wav\r\n\r\n", boundary);
    char part_tail[128];
    int tail_len = snprintf(part_tail, sizeof(part_tail), "\r\n--%s--\r\n", boundary);
    size_t total = (size_t)head_len + wav_len + (size_t)tail_len;
    char *body = heap_caps_malloc(total, MALLOC_CAP_SPIRAM);
    if (!body) {
        return -1;
    }
    memcpy(body, part_head, head_len);
    memcpy(body + head_len, wav, wav_len);
    memcpy(body + head_len + wav_len, part_tail, tail_len);
    char content_type[128];
    snprintf(content_type, sizeof(content_type), "multipart/form-data; boundary=%s", boundary);
    char resp[RESP_CAP];
    char url[512];
    build_url(url, sizeof(url), "/api/v1/voice/analyze");
    int status = http_request("POST", url, content_type, ctx->access_token, NULL, 0,
                              body, total, resp, sizeof(resp));
    heap_caps_free(body);
    if (status != 200) {
        ESP_LOGW(TAG, "voice/analyze HTTP %d", status);
        return -1;
    }
    int code = 0;
    cJSON *root = parse_api_ok(resp, &code);
    if (!root) {
        return code ? code : -1;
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

static const char *map_emotion_tag(const char *ser) {
    if (!ser) return "nervous";
    if (strcasecmp(ser, "happy") == 0) return "happy";
    if (strcasecmp(ser, "sad") == 0) return "sad";
    if (strcasecmp(ser, "angry") == 0) return "angry";
    if (strcasecmp(ser, "fearful") == 0 || strcasecmp(ser, "scared") == 0) return "scared";
    if (strcasecmp(ser, "surprised") == 0 || strcasecmp(ser, "nervous") == 0) return "nervous";
    return "nervous";
}

int dev_create_session(term_ctx_t *ctx, const char *emotion_tag) {
    const char *tag = emotion_tag && emotion_tag[0] ? emotion_tag : map_emotion_tag(ctx->emotion_tag);
    char body[256];
    snprintf(body, sizeof(body), "{\"emotionTag\":\"%s\",\"channel\":\"device\"}", tag);
    char resp[RESP_CAP];
    int status = http_post_json("/api/v1/chat/sessions", ctx->access_token, body, resp, sizeof(resp));
    if (status == 401) {
        return 401;
    }
    if (status != 200) {
        return -1;
    }
    int code = 0;
    cJSON *root = parse_api_ok(resp, &code);
    if (!root) {
        return code ? code : -1;
    }
    cJSON *data = cJSON_GetObjectItem(root, "data");
    const char *sid = data ? json_str(data, "sessionId") : NULL;
    if (sid) {
        snprintf(ctx->session_id, sizeof(ctx->session_id), "%s", sid);
        snprintf(ctx->emotion_tag, sizeof(ctx->emotion_tag), "%s", tag);
    }
    cJSON_Delete(root);
    return sid ? 0 : -1;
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
                         sse_event_cb_t cb, void *user) {
    if (!ctx->session_id[0] || !ctx->access_token[0]) {
        return -1;
    }
    cJSON *root = cJSON_CreateObject();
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
    esp_http_client_config_t cfg = {
        .url = url,
        .method = HTTP_METHOD_POST,
        .timeout_ms = 30000,
        .crt_bundle_attach = esp_crt_bundle_attach,
    };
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
    esp_http_client_set_post_field(client, body, (int)strlen(body));
    esp_err_t err = esp_http_client_open(client, (int)strlen(body));
    if (err == ESP_OK) {
        esp_http_client_write(client, body, (int)strlen(body));
        esp_http_client_fetch_headers(client);
    }
    free(body);
    int status = (err == ESP_OK) ? esp_http_client_get_status_code(client) : -1;
    int ret = (status == 200) ? 0 : -1;
    if (ret == 0) {
        sse_parser_t *parser = calloc(1, sizeof(*parser));
        sse_bridge_t bridge = {.cb = cb, .user = user};
        if (!parser) {
            esp_http_client_close(client);
            esp_http_client_cleanup(client);
            return -1;
        }
        sse_parser_init(parser, sse_event_adapter, &bridge);
        char chunk[1024];
        while (true) {
            int r = esp_http_client_read(client, chunk, sizeof(chunk));
            if (r <= 0) {
                break;
            }
            sse_parser_feed(parser, chunk, (size_t)r);
        }
        free(parser);
    }
    esp_http_client_close(client);
    esp_http_client_cleanup(client);
    return ret;
}

int dev_tts_synthesize(term_ctx_t *ctx, const char *text, const char *emotion,
                       uint8_t *out_buf, size_t max_len, size_t *out_len) {
    cJSON *root = cJSON_CreateObject();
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
    if (status != 200) {
        ESP_LOGW(TAG, "tts/synthesize HTTP %d", status);
        return -1;
    }
    return 0;
}

void dev_close_session(term_ctx_t *ctx) {
    if (!ctx->session_id[0]) {
        return;
    }
    char path[160];
    snprintf(path, sizeof(path), "/api/v1/sessions/%s/close", ctx->session_id);
    char resp[1024];
    http_post_json(path, ctx->access_token, "{}", resp, sizeof(resp));
    ctx->session_id[0] = '\0';
}
