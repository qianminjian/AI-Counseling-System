#pragma once
#include <stdbool.h>
#include <stdint.h>

/**
 * 流式分句 TTS 队列与播放任务（doing/100 §5.4/§5.5，HW-001/HW-006）。
 *
 * SSE token 回调通过 tts_player_enqueue() 逐句入队；独立任务按序执行
 * tts/synthesize → MP3 播放（失败重试一次后跳过仅保留字幕）。
 * 说话键/跳过键通过 abort 标志中断当前播放并清空后续句子。
 */

/** 初始化队列、事件组、PSRAM 音频缓冲并启动播放任务；失败返回 false */
bool tts_player_init(void);

/** 开启新一轮对话（turn_seq 递增并使旧队列项失效）；abort 清零。返回新 turn_seq */
uint32_t tts_player_begin_turn(void);

void tts_player_set_abort(bool abort);
bool tts_player_aborted(void);
const volatile bool *tts_player_abort_ptr(void);

/** 入队一句待播报文本（内部检查 abort / turn_seq / 队列满）；成功返回 true */
bool tts_player_enqueue(const char *text, const char *emotion, uint32_t turn_seq);

/** 等待所有已入队句子播报完成；stop_on_abort=true 时 abort 立即返回 false */
bool tts_player_wait_idle(uint32_t timeout_ms, bool stop_on_abort);
