#pragma once
#include <stddef.h>

typedef void (*sse_data_cb_t)(const char *data, void *user);

/**
 * 轻量 SSE 行解析器（doing/100 §5.5）：处理跨 chunk 半行缓冲，
 * 遇到 data: 行回调 payload（空白行结束事件）。
 */
typedef struct {
    char line[4096];
    size_t len;
    sse_data_cb_t cb;
    void *user;
} sse_parser_t;

void sse_parser_init(sse_parser_t *p, sse_data_cb_t cb, void *user);
void sse_parser_feed(sse_parser_t *p, const char *data, size_t len);
/** 流结束且最后一行无换行时冲刷剩余行（幂等） */
void sse_parser_finish(sse_parser_t *p);
