package com.frontier.kaoyan.backend.studyplan.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import java.util.List;

public record StudyWeeklyPlanRequest(
    String phaseId,
    @NotBlank String weekLabel,
    @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String startDate,
    @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String endDate,
    @NotBlank String goal,
    @NotBlank String focus,
    @NotBlank String summary,
    @NotEmpty List<@NotBlank String> focusSubjects,
    @NotBlank String subjectDistribution
) {
}
