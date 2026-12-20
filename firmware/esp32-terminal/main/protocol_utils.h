#pragma once
#include <stdbool.h>

/**
 * 设备端纯协议工具（无 ESP-IDF 依赖，可由宿主机单测验证）。
 */

/** 将 /voice/analyze 返回的 emotion.labelEn 映射为会话 emotionTag（doing/100 §4.7，保守策略） */
const char *protocol_emotion_tag_from_label(const char *label);

/** 校验 11 位设备码（DeviceCodeUtil：10 位 base32 + Luhn mod-32 校验位） */
bool protocol_device_code_valid(const char *code);
