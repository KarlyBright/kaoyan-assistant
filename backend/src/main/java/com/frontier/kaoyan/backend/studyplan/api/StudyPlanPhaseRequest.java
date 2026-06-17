package com.frontier.kaoyan.backend.studyplan.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record StudyPlanPhaseRequest(
    @NotBlank String name,
    @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String startDate,
    @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String endDate,
    @NotBlank String goal,
    @NotBlank String completionCriteria,
    @Min(0) @Max(100) Integer progress
) {
}
