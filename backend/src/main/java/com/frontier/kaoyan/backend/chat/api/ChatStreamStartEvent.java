package com.frontier.kaoyan.backend.chat.api;

public record ChatStreamStartEvent(
    String sessionId,
    ChatMessageResponse userMessage,
    ChatMessageResponse assistantMessage,
    ChatStructuredPayloadResponse structuredPayload
) {
}
