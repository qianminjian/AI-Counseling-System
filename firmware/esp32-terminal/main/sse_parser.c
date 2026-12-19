#include "sse_parser.h"
#include <string.h>

void sse_parser_init(sse_parser_t *p, sse_data_cb_t cb, void *user) {
    if (!p) {
        return;
    }
    p->len = 0;
    p->cb = cb;
    p->user = user;
}

void sse_parser_feed(sse_parser_t *p, const char *data, size_t len) {
    if (!p || !data) {
        return;
    }
    for (size_t i = 0; i < len; i++) {
        char c = data[i];
        if (c == '\n') {
            p->line[p->len] = '\0';
            if (p->len >= 5 && strncmp(p->line, "data:", 5) == 0 && p->cb) {
                const char *payload = p->line + 5;
                if (*payload == ' ') {
                    payload++;
                }
                p->cb(payload, p->user);
            }
            p->len = 0;
        } else if (c != '\r') {
            if (p->len < sizeof(p->line) - 1) {
                p->line[p->len++] = c;
            } else {
                /* 超长行丢弃（保护固定缓冲） */
                p->len = 0;
            }
        }
    }
}
