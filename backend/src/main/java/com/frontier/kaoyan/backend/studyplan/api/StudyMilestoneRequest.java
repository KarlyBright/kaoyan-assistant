package com.frontier.kaoyan.backend.studyplan.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;

public record StudyMilestoneRequest(
    @NotBlank String title,
    String description,
    @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String deadline,
    @Min(0) @Max(100) Integer progress,
    @NotNull @PositiveOrZero Integer subtaskTotal,
    @NotNull @PositiveOrZero Integer subtaskDone
) {
}
