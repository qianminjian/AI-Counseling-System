#pragma once
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

/**
 * 流式回复分句器（doing/100 §5.4 / HW-002）。
 *
 * 规则：
 * - 句末标点：。！？；以及 ASCII ! ? ; \n（不切分中文逗号、顿号）
 * - 至少 6 个非空白字符才成句，不足时与下一句合并
 * - 单句最长 450 字符（低于服务端 TTS 500 字上限），超出提前切分
 * - 支持 UTF-8 多字节字符跨 feed 分片
 * - 纯 C 无 ESP-IDF 依赖，可由宿主机单测验证
 */
#define SENTENCE_MIN_CHARS 6
#define SENTENCE_MAX_CHARS 450
#define SENTENCE_BUF_CAP 2048

typedef void (*sentence_flush_cb_t)(const char *sentence, void *user);

typedef struct {
    char buf[SENTENCE_BUF_CAP];
    size_t len;
    int chars;
    uint8_t utf8_tmp[4];
    int utf8_len;
    int utf8_expected;
    sentence_flush_cb_t cb;
    void *user;
} sentence_splitter_t;

void sentence_splitter_init(sentence_splitter_t *s, sentence_flush_cb_t cb, void *user);
void sentence_splitter_feed(sentence_splitter_t *s, const char *text);
void sentence_splitter_finish(sentence_splitter_t *s);
