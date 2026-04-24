package com.frontier.kaoyan.backend.chat.api;

import java.util.List;

public record PlanSuggestionPayload(
    String targetSchool,
    String targetMajor,
    String currentProgress,
    int dailyHours,
    String examDate,
    List<String> examSubjects,
    List<String> globalPlan,
    List<SuggestedPhasePayload> suggestedPhases,
    List<SuggestedWeekPayload> futureWeeks
) {
}
