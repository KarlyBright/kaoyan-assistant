package com.frontier.kaoyan.backend.chat.api;

import jakarta.validation.constraints.NotBlank;

public record StreamChatMessageRequest(
    @NotBlank String message,
    String scene,
    ProfileHintRequest profileHint
) {
}
