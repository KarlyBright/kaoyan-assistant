package com.frontier.kaoyan.backend.chat.glm;

import java.util.List;

public record GlmChatRequest(
    String model,
    List<GlmChatMessage> messages,
    boolean stream
) {
}
