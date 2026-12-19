#pragma once
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define TERM_MAX_CHILDREN 8

typedef struct {
    char profile_id[48];
    char nickname[64];
} term_child_t;

typedef struct {
    char device_code[24];
    char sn[32];
    char device_token[512];
    char device_secret[128];

    char access_token[1024];
    char display_name[64];
    char current_profile_id[48];
    char session_id[48];
    char emotion_tag[16];
    char voice_persona[32];
    int volume;

    bool bound;
    term_child_t children[TERM_MAX_CHILDREN];
    int child_count;
    char default_profile_id[48];
} term_ctx_t;

/* 全局上下文（单实例终端） */
extern term_ctx_t g_ctx;
