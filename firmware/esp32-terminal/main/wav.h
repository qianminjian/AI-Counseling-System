#pragma once
#include <stdint.h>
#include <stddef.h>
#include "format_wav.h"

#define WAV_HEADER_SIZE 44

/** 写入 16-bit PCM WAV 头（复用官方例程 format_wav.h 的 wav_header_t/WAV_HEADER_PCM_DEFAULT） */
void wav_write_header(uint8_t *buf, uint32_t pcm_bytes, uint32_t sample_rate, uint16_t channels);
