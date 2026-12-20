#pragma once
#include "app.h"
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

/**
 * 设备端服务端客户端（doing/100 §4.4/§5.5）。
 *
 * 返回值约定（除文档关闭外）：
 *   0     成功
 *   > 0   HTTP 状态码（非 200）或服务端 ApiResponse.code（HTTP 200 但 code!=0）
 *   < 0   网络/协议错误（-1）
 */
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
int dev_create_session(term_ctx_t *ctx, const char *emotion_label);
/**
 * 发送消息并接收 SSE 流。
 * abort_flag 为 true 时主循环中止读取（播放期间说话键/跳过键中断）。
 */
int dev_send_message_sse(term_ctx_t *ctx, const char *content,
                         const char *voice_emotion, double voice_conf,
                         sse_event_cb_t cb, void *user,
                         const volatile bool *abort_flag);
int dev_tts_synthesize(term_ctx_t *ctx, const char *text, const char *emotion,
                       uint8_t *out_buf, size_t max_len, size_t *out_len);
void dev_close_session(term_ctx_t *ctx);
