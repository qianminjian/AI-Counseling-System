#include "sentence_splitter.h"
#include "protocol_utils.h"
#include "sse_parser.h"
#include "wav.h"

#include <stdio.h>
#include <string.h>
#include <stdint.h>

static int g_failures = 0;
static int g_checks = 0;

#define CHECK(cond, msg) do { \
    g_checks++; \
    if (!(cond)) { \
        fprintf(stderr, "FAIL: %s (%s:%d)\n", msg, __FILE__, __LINE__); \
        g_failures++; \
    } \
} while (0)

/* ---------- sentence splitter fixtures ---------- */
#define MAX_FLUSHES 32
typedef struct {
    char items[MAX_FLUSHES][SENTENCE_BUF_CAP];
    int count;
} flush_log_t;

static void log_flush(const char *sentence, void *user) {
    flush_log_t *log = (flush_log_t *)user;
    if (log->count < MAX_FLUSHES) {
        snprintf(log->items[log->count], sizeof(log->items[0]), "%s", sentence);
        log->count++;
    }
}

static void reset_log(flush_log_t *log) {
    memset(log, 0, sizeof(*log));
}

static void test_sentence_merges_short_sentence(void) {
    sentence_splitter_t sp;
    flush_log_t log;
    reset_log(&log);
    sentence_splitter_init(&sp, log_flush, &log);
    sentence_splitter_feed(&sp, "你好呀！今天天气真不错。我们一起去公园玩吧？好的");
    sentence_splitter_finish(&sp);
    CHECK(log.count == 3, "short sentence merges into next sentence");
    CHECK(strcmp(log.items[0], "你好呀！今天天气真不错。") == 0, "merged sentence 1 content");
    CHECK(strcmp(log.items[1], "我们一起去公园玩吧？") == 0, "sentence 2 content");
    CHECK(strcmp(log.items[2], "好的") == 0, "trailing fragment flushed on finish");
}

static void test_sentence_ignores_comma_and_enumeration(void) {
    sentence_splitter_t sp;
    flush_log_t log;
    reset_log(&log);
    sentence_splitter_init(&sp, log_flush, &log);
    sentence_splitter_feed(&sp, "苹果，香蕉、橘子。今天真开心！");
    sentence_splitter_finish(&sp);
    CHECK(log.count == 2, "comma/、 do not split sentences");
    CHECK(strcmp(log.items[0], "苹果，香蕉、橘子。") == 0, "first sentence retains comma/、");
    CHECK(strcmp(log.items[1], "今天真开心！") == 0, "fullwidth exclamation ends sentence");
}

static void test_sentence_fullwidth_and_ascii_punctuation(void) {
    sentence_splitter_t sp;
    flush_log_t log;
    reset_log(&log);
    sentence_splitter_init(&sp, log_flush, &log);
    sentence_splitter_feed(&sp, "你好呀朋友！再见啦朋友？好的呀谢谢你；今天真的很开心!明天也要来玩。");
    sentence_splitter_finish(&sp);
    CHECK(log.count == 5, "all four sentence delimiters produced sentences");
    CHECK(strcmp(log.items[0], "你好呀朋友！") == 0, "fullwidth !");
    CHECK(strcmp(log.items[1], "再见啦朋友？") == 0, "fullwidth ?");
    CHECK(strcmp(log.items[2], "好的呀谢谢你；") == 0, "fullwidth ;");
    CHECK(strcmp(log.items[3], "今天真的很开心!") == 0, "ascii !");
    CHECK(strcmp(log.items[4], "明天也要来玩。") == 0, "fullwidth 。");
}

static void test_sentence_utf8_split_across_feeds(void) {
    sentence_splitter_t sp;
    flush_log_t log;
    reset_log(&log);
    sentence_splitter_init(&sp, log_flush, &log);
    const char *text = "今天天气真开心！我们出去玩吧？";
    for (size_t i = 0; i < strlen(text); i++) {
        sentence_splitter_feed(&sp, (char[]){text[i], '\0'});
    }
    sentence_splitter_finish(&sp);
    CHECK(log.count == 2, "byte-by-byte UTF-8 feed works");
    CHECK(strcmp(log.items[0], "今天天气真开心！") == 0, "utf8 split sentence 0");
    CHECK(strcmp(log.items[1], "我们出去玩吧？") == 0, "utf8 split sentence 1");
}

static void test_sentence_min_length_and_finish(void) {
    sentence_splitter_t sp;
    flush_log_t log;
    reset_log(&log);
    sentence_splitter_init(&sp, log_flush, &log);
    sentence_splitter_feed(&sp, "好的。");
    CHECK(log.count == 0, "short sentence waits for merge or finish");
    sentence_splitter_finish(&sp);
    CHECK(log.count == 1 && strcmp(log.items[0], "好的。") == 0, "finish flushes short reminder");
    sentence_splitter_finish(&sp);
    CHECK(log.count == 1, "finish is idempotent");
}

static void test_sentence_max_length_flush(void) {
    sentence_splitter_t sp;
    flush_log_t log;
    reset_log(&log);
    sentence_splitter_init(&sp, log_flush, &log);
    char input[470];
    memset(input, 'a', 460);
    input[460] = '\0';
    sentence_splitter_feed(&sp, input);
    sentence_splitter_finish(&sp);
    CHECK(log.count == 2, "long sentence split at max length");
    CHECK(strlen(log.items[0]) == SENTENCE_MAX_CHARS, "first chunk equals max chars");
    CHECK(strlen(log.items[1]) == 10, "remainder flushed");
}

static void test_sentence_newline_and_leading_space(void) {
    sentence_splitter_t sp;
    flush_log_t log;
    reset_log(&log);
    sentence_splitter_init(&sp, log_flush, &log);
    sentence_splitter_feed(&sp, "   今天天气真不错\n晚安");
    sentence_splitter_finish(&sp);
    CHECK(log.count == 2, "newline flushes after >=6 chars");
    CHECK(strcmp(log.items[0], "今天天气真不错\n") == 0, "leading spaces trimmed");
    CHECK(strcmp(log.items[1], "晚安") == 0, "tail after newline");
}

static void test_sentence_count_excludes_spaces(void) {
    sentence_splitter_t sp;
    flush_log_t log;
    reset_log(&log);
    sentence_splitter_init(&sp, log_flush, &log);
    sentence_splitter_feed(&sp, "你 好 呀！");
    CHECK(log.count == 0, "spaces not counted toward 6-char minimum");
    sentence_splitter_feed(&sp, "今天不错。");
    sentence_splitter_finish(&sp);
    CHECK(log.count == 1, "merged after enough non-space chars");
    CHECK(strcmp(log.items[0], "你 好 呀！今天不错。") == 0, "space-preserved merged sentence");
}

/* ---------- protocol utils ---------- */
static void test_emotion_mapping(void) {
    CHECK(strcmp(protocol_emotion_tag_from_label("happy"), "happy") == 0, "happy mapped");
    CHECK(strcmp(protocol_emotion_tag_from_label("SAD"), "sad") == 0, "case-insensitive sad");
    CHECK(strcmp(protocol_emotion_tag_from_label("fearful"), "scared") == 0, "fearful->scared");
    CHECK(strcmp(protocol_emotion_tag_from_label("scared"), "scared") == 0, "scared identity");
    CHECK(strcmp(protocol_emotion_tag_from_label("surprised"), "nervous") == 0, "surprised->nervous");
    CHECK(strcmp(protocol_emotion_tag_from_label("neutral"), "nervous") == 0, "neutral->nervous conservative");
    CHECK(strcmp(protocol_emotion_tag_from_label("unknown"), "nervous") == 0, "unknown->nervous");
    CHECK(strcmp(protocol_emotion_tag_from_label(NULL), "nervous") == 0, "null->nervous");
    CHECK(strcmp(protocol_emotion_tag_from_label(""), "nervous") == 0, "empty->nervous");
}

static void test_device_code_validation(void) {
    CHECK(protocol_device_code_valid("ZC5U6KCFSJN"), "BB-2026-000123 code valid");
    CHECK(protocol_device_code_valid("PJSJA9UYANR"), "BB-2026-000456 code valid");
    CHECK(protocol_device_code_valid("YP8USPR2Q3F"), "BOBO-TEST-0001 code valid");
    CHECK(!protocol_device_code_valid("AC5U6KCFSJN"), "tampered payload rejected");
    CHECK(!protocol_device_code_valid("ZC5U6KCFSJ"), "too short rejected");
    CHECK(!protocol_device_code_valid("zc5u6kcfsjn"), "lowercase rejected");
    CHECK(!protocol_device_code_valid("ZC5U6KCFSJO"), "ambiguous O rejected");
    CHECK(!protocol_device_code_valid(NULL), "null rejected");
}

/* ---------- SSE parser ---------- */
typedef struct {
    char items[8][4096];
    int count;
} sse_log_t;

static void sse_log_cb(const char *data, void *user) {
    sse_log_t *log = (sse_log_t *)user;
    if (log->count < 8) {
        snprintf(log->items[log->count], sizeof(log->items[0]), "%s", data);
        log->count++;
    }
}

static void test_sse_parser_cross_chunk_and_crlf(void) {
    sse_parser_t p;
    sse_log_t log = {0};
    sse_parser_init(&p, sse_log_cb, &log);
    const char *chunk1 = "data:{\"type\":\"tok";
    const char *chunk2 = "en\",\"content\":\"你好\"}\r\n\r\ndata:{\"type\":\"done\"}\n";
    sse_parser_feed(&p, chunk1, strlen(chunk1));
    CHECK(log.count == 0, "partial line not emitted");
    sse_parser_feed(&p, chunk2, strlen(chunk2));
    CHECK(log.count == 2, "two SSE events parsed");
    CHECK(strcmp(log.items[0], "{\"type\":\"token\",\"content\":\"你好\"}") == 0, "first SSE payload");
    CHECK(strcmp(log.items[1], "{\"type\":\"done\"}") == 0, "second SSE payload");
}

static void test_sse_parser_finish_and_ignore_non_data(void) {
    sse_parser_t p;
    sse_log_t log = {0};
    sse_parser_init(&p, sse_log_cb, &log);
    const char *chunk = ": comment\n\nevent: ping\ndata: {\"type\":\"token\",\"content\":\"a\"}\n";
    sse_parser_feed(&p, chunk, strlen(chunk));
    CHECK(log.count == 1, "only data line parsed");
    sse_parser_finish(&p);
    CHECK(log.count == 1, "finish does not duplicate already newline-terminated line");
    const char *tail = "data:{\"type\":\"done\"}";
    sse_parser_feed(&p, tail, strlen(tail));
    sse_parser_finish(&p);
    CHECK(log.count == 2 && strcmp(log.items[1], "{\"type\":\"done\"}") == 0,
          "finish flushes trailing line without newline");
}

/* ---------- WAV ---------- */
static void test_wav_header(void) {
    uint8_t hdr[WAV_HEADER_SIZE];
    memset(hdr, 0xAA, sizeof(hdr));
    wav_write_header(hdr, 3200, 16000, 1);
    CHECK(sizeof(wav_header_t) == WAV_HEADER_SIZE, "wav_header_t size is 44");
    CHECK(memcmp(hdr, "RIFF", 4) == 0, "RIFF magic");
    CHECK(memcmp(hdr + 8, "WAVE", 4) == 0, "WAVE magic");
    CHECK(memcmp(hdr + 12, "fmt ", 4) == 0, "fmt chunk");
    CHECK(memcmp(hdr + 36, "data", 4) == 0, "data chunk");
    uint32_t chunk_size = 0, sample_rate = 0, byte_rate = 0, data_size = 0;
    uint16_t fmt = 0, ch = 0, align = 0, bits = 0;
    memcpy(&chunk_size, hdr + 4, 4);
    memcpy(&fmt, hdr + 20, 2);
    memcpy(&ch, hdr + 22, 2);
    memcpy(&sample_rate, hdr + 24, 4);
    memcpy(&byte_rate, hdr + 28, 4);
    memcpy(&align, hdr + 32, 2);
    memcpy(&bits, hdr + 34, 2);
    memcpy(&data_size, hdr + 40, 4);
    CHECK(chunk_size == 3200 + 36, "RIFF size");
    CHECK(fmt == 1 && ch == 1, "PCM mono");
    CHECK(sample_rate == 16000, "sample rate 16k");
    CHECK(byte_rate == 32000, "byte rate 32000");
    CHECK(align == 2 && bits == 16, "16-bit alignment");
    CHECK(data_size == 3200, "data size");
}

int main(void) {
    test_sentence_merges_short_sentence();
    test_sentence_ignores_comma_and_enumeration();
    test_sentence_fullwidth_and_ascii_punctuation();
    test_sentence_utf8_split_across_feeds();
    test_sentence_min_length_and_finish();
    test_sentence_max_length_flush();
    test_sentence_newline_and_leading_space();
    test_sentence_count_excludes_spaces();
    test_emotion_mapping();
    test_device_code_validation();
    test_sse_parser_cross_chunk_and_crlf();
    test_sse_parser_finish_and_ignore_non_data();
    test_wav_header();
    if (g_failures == 0) {
        printf("OK: %d host checks passed\n", g_checks);
        return 0;
    }
    fprintf(stderr, "FAILED: %d of %d checks failed\n", g_failures, g_checks);
    return 1;
}
