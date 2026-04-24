package com.frontier.kaoyan.backend.chat.api;

public record ChatSessionResponse(
    String id,
    String title,
    long createdAt,
    long updatedAt
) {
}
