package com.mindsafe.api.dto.chat;

import jakarta.validation.constraints.NotBlank;

/**
 * 创建对话会话请求
 */
public record CreateSessionRequest(
        @NotBlank(message = "情绪标签不能为空")
        String emotionTag,
        String channel,
        /** doing/102 Phase B：toC 可选会话模式（companion_chat|story|knowledge|song）；toB 忽略 */
        String mode
) {
    public CreateSessionRequest {
        if (channel == null || channel.isBlank()) {
            channel = "web";
        }
    }

    /** 向后兼容 2 参数构造（既有测试/调用方） */
    public CreateSessionRequest(String emotionTag, String channel) {
        this(emotionTag, channel, null);
    }
}
