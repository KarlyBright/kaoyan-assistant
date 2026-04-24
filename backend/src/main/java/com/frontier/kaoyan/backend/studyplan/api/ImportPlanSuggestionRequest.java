package com.frontier.kaoyan.backend.studyplan.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import java.util.List;

public record ImportPlanSuggestionRequest(
    @NotBlank String targetSchool,
    @NotBlank String targetMajor,
    @NotBlank String currentProgress,
    @Min(1) @Max(16) int dailyHours,
    @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String examDate,
    @NotEmpty List<@NotBlank String> examSubjects,
    List<String> globalPlan,
    @NotEmpty List<@Valid SuggestedPhaseRequest> suggestedPhases,
    @NotEmpty List<@Valid SuggestedWeekRequest> futureWeeks
) {

    public record SuggestedPhaseRequest(
        @NotBlank String title,
        @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String startDate,
        @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String endDate,
        @NotBlank String goal,
        @NotEmpty List<@NotBlank String> checklist
    ) {
    }

    public record SuggestedWeekRequest(
        @NotBlank String title,
        @NotBlank String goal,
        @NotBlank String focus,
        @NotEmpty List<@NotBlank String> tasks,
        List<@Valid SuggestedDayRequest> dailyPlan
    ) {
    }

    public record SuggestedDayRequest(
        @NotBlank String dayLabel,
        @NotBlank String focus,
        @NotEmpty List<@NotBlank String> tasks
    ) {
    }
}
