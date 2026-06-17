package com.frontier.kaoyan.backend.chat;

import java.util.List;

public record ChatCompletionRequest(
    String model,
    List<ChatCompletionMessage> messages,
    boolean stream
) {
}
