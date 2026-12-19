#include "wav.h"
#include <string.h>

void wav_write_header(uint8_t *buf, uint32_t pcm_bytes, uint32_t sample_rate, uint16_t channels) {
    /* 复用官方例程 04-audio_es7210 的 format_wav.h（Espressif CC0/Unlicense） */
    wav_header_t header = WAV_HEADER_PCM_DEFAULT(pcm_bytes, 16, sample_rate, channels);
    memcpy(buf, &header, sizeof(wav_header_t));
}
