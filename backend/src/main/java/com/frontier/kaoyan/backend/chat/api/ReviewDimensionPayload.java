package com.frontier.kaoyan.backend.chat.api;

public record ReviewDimensionPayload(
    String title,
    int score,
    String comment
) {
}
