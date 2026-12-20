#include "protocol_utils.h"
#include <string.h>

static const char DEVICE_CODE_ALPHABET[] = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
#define DEVICE_CODE_LEN 11

static bool equals_ignore_case(const char *a, const char *b) {
    if (!a || !b) {
        return false;
    }
    while (*a && *b) {
        char ca = *a++;
        char cb = *b++;
        if (ca >= 'A' && ca <= 'Z') ca = (char)(ca - 'A' + 'a');
        if (cb >= 'A' && cb <= 'Z') cb = (char)(cb - 'A' + 'a');
        if (ca != cb) {
            return false;
        }
    }
    return *a == '\0' && *b == '\0';
}

const char *protocol_emotion_tag_from_label(const char *label) {
    if (!label) {
        return "nervous";
    }
    if (equals_ignore_case(label, "happy")) return "happy";
    if (equals_ignore_case(label, "sad")) return "sad";
    if (equals_ignore_case(label, "angry")) return "angry";
    if (equals_ignore_case(label, "fearful") || equals_ignore_case(label, "scared")) return "scared";
    if (equals_ignore_case(label, "surprised") || equals_ignore_case(label, "nervous")) return "nervous";
    /* neutral / unknown / other → nervous（与 doing/100 §4.7 保守映射一致） */
    return "nervous";
}

static int alphabet_index(char c) {
    const char *hit = strchr(DEVICE_CODE_ALPHABET, c);
    return hit ? (int)(hit - DEVICE_CODE_ALPHABET) : -1;
}

bool protocol_device_code_valid(const char *code) {
    if (!code || strlen(code) != DEVICE_CODE_LEN) {
        return false;
    }
    int sum = 0;
    for (int i = DEVICE_CODE_LEN - 1; i >= 0; i--) {
        int value = alphabet_index(code[i]);
        if (value < 0) {
            return false;
        }
        int pos_from_right = DEVICE_CODE_LEN - i; /* 1-based */
        if (pos_from_right % 2 == 0) {
            value = (value * 2) % 32;
        }
        sum += value;
    }
    return sum % 32 == 0;
}
