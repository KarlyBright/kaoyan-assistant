package com.frontier.kaoyan.backend.chat.api;

import jakarta.validation.constraints.NotBlank;

public record AnalyzeMoodRequest(@NotBlank String message) {
}
