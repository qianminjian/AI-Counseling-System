#pragma once
#include "app.h"
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

typedef void (*ui_talk_cb_t)(bool pressed);
typedef void (*ui_child_cb_t)(int index);

void board_init(void);
void board_set_ui_callbacks(ui_talk_cb_t talk_cb, ui_child_cb_t child_cb);

void ui_status(const char *title, const char *body);
void ui_append_reply(const char *text);
void ui_show_children(const term_child_t *children, int count);
void ui_show_idle(const char *nickname);
bool board_boot_button_pressed(void);
void board_set_volume(int volume);

/* audio */
bool audio_init(void);
/** 录音并写入 WAV 到 wav_buf（返回总字节数，失败 -1）；release_flag 为 true 时提前结束 */
int audio_record_wav(uint8_t *wav_buf, size_t max_bytes, uint32_t max_ms, const volatile bool *stop_flag,
                     const volatile bool *release_flag);
bool audio_play_mp3(const uint8_t *mp3, size_t len, const volatile bool *stop_flag);
