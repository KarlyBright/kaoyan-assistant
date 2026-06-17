package com.frontier.kaoyan.backend.studyplan.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import java.util.List;

public record StudyPlanProfileRequest(
    @NotBlank String targetSchool,
    @NotBlank String targetMajor,
    @NotEmpty List<@NotBlank String> examSubjects,
    @Min(1) @Max(16) Integer dailyHours,
    @NotBlank String currentProgress,
    @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String examDate
) {
}
