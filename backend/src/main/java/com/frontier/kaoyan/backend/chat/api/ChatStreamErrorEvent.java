package com.frontier.kaoyan.backend.chat.api;

public record ChatStreamErrorEvent(
    String sessionId,
    ChatMessageResponse assistantMessage,
    String message,
    String code,
    boolean retryable,
    int statusCode,
    ChatStructuredPayloadResponse structuredPayload
) {
}
