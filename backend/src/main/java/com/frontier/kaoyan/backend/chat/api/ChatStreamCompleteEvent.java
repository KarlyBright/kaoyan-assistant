package com.frontier.kaoyan.backend.chat.api;

public record ChatStreamCompleteEvent(
    String sessionId,
    ChatMessageResponse assistantMessage,
    ChatStructuredPayloadResponse structuredPayload
) {
}
