#include "sentence_splitter.h"
#include <string.h>

static bool is_space_cp(uint32_t cp) {
    return cp == ' ' || cp == '\t' || cp == '\r' || cp == '\n';
}

static bool is_sentence_end_cp(uint32_t cp) {
    return cp == '!' || cp == '?' || cp == ';' || cp == '\n'
        || cp == 0x3002 /* 。 */
        || cp == 0xFF01 /* ！ */
        || cp == 0xFF1F /* ？ */
        || cp == 0xFF1B; /* ； */
}

static void flush_sentence(sentence_splitter_t *s) {
    if (s->len > 0) {
        s->buf[s->len] = '\0';
        if (s->cb) {
            s->cb(s->buf, s->user);
        }
    }
    s->len = 0;
    s->chars = 0;
    s->buf[0] = '\0';
}

static size_t encode_utf8(uint32_t cp, char *out) {
    if (cp < 0x80) {
        out[0] = (char)cp;
        return 1;
    }
    if (cp < 0x800) {
        out[0] = (char)(0xC0 | (cp >> 6));
        out[1] = (char)(0x80 | (cp & 0x3F));
        return 2;
    }
    if (cp < 0x10000) {
        out[0] = (char)(0xE0 | (cp >> 12));
        out[1] = (char)(0x80 | ((cp >> 6) & 0x3F));
        out[2] = (char)(0x80 | (cp & 0x3F));
        return 3;
    }
    out[0] = (char)(0xF0 | (cp >> 18));
    out[1] = (char)(0x80 | ((cp >> 12) & 0x3F));
    out[2] = (char)(0x80 | ((cp >> 6) & 0x3F));
    out[3] = (char)(0x80 | (cp & 0x3F));
    return 4;
}

static void process_cp(sentence_splitter_t *s, uint32_t cp) {
    /* 句首空白丢弃，避免字幕/TTS 出现前导空白 */
    if (s->len == 0 && is_space_cp(cp)) {
        return;
    }
    /* 达到单句上限后先切分，保证单次 TTS 不超过 500 字 */
    if (s->chars >= SENTENCE_MAX_CHARS) {
        flush_sentence(s);
        if (is_space_cp(cp)) {
            return;
        }
    }
    char enc[4];
    size_t n = encode_utf8(cp, enc);
    if (s->len + n >= sizeof(s->buf)) {
        flush_sentence(s);
        if (is_space_cp(cp)) {
            return;
        }
    }
    memcpy(s->buf + s->len, enc, n);
    s->len += n;
    s->buf[s->len] = '\0';
    if (!is_space_cp(cp)) {
        s->chars++;
    }
    if ((is_sentence_end_cp(cp) && s->chars >= SENTENCE_MIN_CHARS)
            || s->chars >= SENTENCE_MAX_CHARS) {
        flush_sentence(s);
    }
}

static void process_byte(sentence_splitter_t *s, uint8_t b) {
    if (s->utf8_expected == 0) {
        if (b < 0x80) {
            process_cp(s, b);
        } else if ((b & 0xE0) == 0xC0) {
            s->utf8_tmp[0] = b;
            s->utf8_len = 1;
            s->utf8_expected = 2;
        } else if ((b & 0xF0) == 0xE0) {
            s->utf8_tmp[0] = b;
            s->utf8_len = 1;
            s->utf8_expected = 3;
        } else if ((b & 0xF8) == 0xF0) {
            s->utf8_tmp[0] = b;
            s->utf8_len = 1;
            s->utf8_expected = 4;
        }
        /* 其它非法字节忽略 */
        return;
    }
    if ((b & 0xC0) != 0x80) {
        /* 非法续字节：丢弃当前不完整序列，并重新解析当前字节 */
        s->utf8_expected = 0;
        s->utf8_len = 0;
        process_byte(s, b);
        return;
    }
    s->utf8_tmp[s->utf8_len++] = b;
    if (s->utf8_len < s->utf8_expected) {
        return;
    }
    uint32_t cp = 0;
    int exp = s->utf8_expected;
    if (exp == 2) {
        cp = ((uint32_t)(s->utf8_tmp[0] & 0x1F) << 6) | (uint32_t)(s->utf8_tmp[1] & 0x3F);
    } else if (exp == 3) {
        cp = ((uint32_t)(s->utf8_tmp[0] & 0x0F) << 12)
           | ((uint32_t)(s->utf8_tmp[1] & 0x3F) << 6)
           | (uint32_t)(s->utf8_tmp[2] & 0x3F);
    } else {
        cp = ((uint32_t)(s->utf8_tmp[0] & 0x07) << 18)
           | ((uint32_t)(s->utf8_tmp[1] & 0x3F) << 12)
           | ((uint32_t)(s->utf8_tmp[2] & 0x3F) << 6)
           | (uint32_t)(s->utf8_tmp[3] & 0x3F);
    }
    s->utf8_expected = 0;
    s->utf8_len = 0;
    process_cp(s, cp);
}

void sentence_splitter_init(sentence_splitter_t *s, sentence_flush_cb_t cb, void *user) {
    if (!s) {
        return;
    }
    memset(s, 0, sizeof(*s));
    s->cb = cb;
    s->user = user;
}

void sentence_splitter_feed(sentence_splitter_t *s, const char *text) {
    if (!s || !text) {
        return;
    }
    for (const unsigned char *p = (const unsigned char *)text; *p; p++) {
        process_byte(s, *p);
    }
}

void sentence_splitter_finish(sentence_splitter_t *s) {
    if (!s) {
        return;
    }
    /* 丢弃不完整 UTF-8 尾字节后输出剩余文本 */
    s->utf8_expected = 0;
    s->utf8_len = 0;
    flush_sentence(s);
}
