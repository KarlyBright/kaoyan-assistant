package com.frontier.kaoyan.backend.chat.api;

public record ChatStreamChunkEvent(
    String assistantMessageId,
    int index,
    String content
) {
}
