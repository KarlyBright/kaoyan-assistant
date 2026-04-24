package com.frontier.kaoyan.backend.chat.glm;

public record GlmChatMessage(
    String role,
    String content
) {
}
