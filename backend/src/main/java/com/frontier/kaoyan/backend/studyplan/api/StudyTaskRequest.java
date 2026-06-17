package com.frontier.kaoyan.backend.studyplan.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;

public record StudyTaskRequest(
    @NotBlank String title,
    Boolean completed,
    @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String date,
    @PositiveOrZero Integer duration,
    String priority
) {
}
