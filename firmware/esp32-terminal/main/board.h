#pragma once
#include "app.h"
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

typedef void (*ui_talk_cb_t)(bool pressed);
typedef void (*ui_child_cb_t)(int index);
typedef void (*ui_skip_cb_t)(void);

void board_init(void);
void board_set_ui_callbacks(ui_talk_cb_t talk_cb, ui_child_cb_t child_cb);
void board_set_skip_callback(ui_skip_cb_t skip_cb);

/* UI 状态页（doing/100 §5.6，中文文案） */
void ui_show_boot(const char *title, const char *body);
void ui_show_unbound(const char *device_code);
void ui_show_no_children(void);
void ui_show_children(const term_child_t *children, int count);
void ui_show_idle(const char *nickname);
void ui_show_listening(void);
void ui_show_thinking(const char *recognized_text);
void ui_show_speaking(const char *nickname);
void ui_show_rest(const char *guidance);
void ui_show_hug(void);
void ui_show_error(const char *message);
void ui_show_toast(const char *message);
void ui_clear_toast(void);
void ui_set_hug_mode(bool enabled);
void ui_set_input_enabled(bool enabled);
void ui_append_reply(const char *text);
void ui_clear_reply(void);

bool board_boot_button_pressed(void);
void board_set_volume(int volume);

/* audio */
bool audio_init(void);
/** 录音并写入 WAV 到 wav_buf（返回总字节数，失败 -1）；release_flag 为 true 时提前结束 */
int audio_record_wav(uint8_t *wav_buf, size_t max_bytes, uint32_t max_ms, const volatile bool *stop_flag,
                     const volatile bool *release_flag);
bool audio_play_mp3(const uint8_t *mp3, size_t len, const volatile bool *stop_flag);
