package com.frontier.kaoyan.backend.chat.api;

public record ChatMessageResponse(
    String id,
    String role,
    String content,
    long timestamp,
    String status,
    ChatStructuredPayloadResponse structuredPayload
) {
}
