package com.frontier.kaoyan.backend.checkin.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record CheckInRequest(@NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String date) {
}
