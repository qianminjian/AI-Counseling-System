#pragma once
#include "app.h"
#include <stddef.h>
#include <stdint.h>

/** SSE 事件回调（type=token/emotion/risk/usage_limit/usage_warning/done/error） */
typedef void (*sse_event_cb_t)(const char *type, const char *content, int risk_level, void *user);

void dev_client_init(term_ctx_t *ctx);

int dev_report_online(term_ctx_t *ctx);
int dev_renew_credentials(term_ctx_t *ctx);
int dev_heartbeat(term_ctx_t *ctx);
int dev_report_status(term_ctx_t *ctx);
int dev_config_pull(term_ctx_t *ctx);
int dev_open_session(term_ctx_t *ctx, const char *profile_id);
int dev_voice_analyze(term_ctx_t *ctx, const uint8_t *wav, size_t wav_len,
                      char *out_text, size_t text_len,
                      char *out_emotion, size_t emotion_len,
                      double *out_conf);
int dev_create_session(term_ctx_t *ctx, const char *emotion_tag);
int dev_send_message_sse(term_ctx_t *ctx, const char *content,
                         const char *voice_emotion, double voice_conf,
                         sse_event_cb_t cb, void *user);
int dev_tts_synthesize(term_ctx_t *ctx, const char *text, const char *emotion,
                       uint8_t *out_buf, size_t max_len, size_t *out_len);
void dev_close_session(term_ctx_t *ctx);
