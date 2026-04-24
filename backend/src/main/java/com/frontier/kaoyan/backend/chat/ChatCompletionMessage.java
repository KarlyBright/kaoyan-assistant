package com.frontier.kaoyan.backend.chat;

public record ChatCompletionMessage(
    String role,
    String content
) {
}
