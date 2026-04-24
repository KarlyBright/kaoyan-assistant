package com.frontier.kaoyan.backend.studyplan.api;

public record PhaseResponse(
    String id,
    String name,
    String startDate,
    String endDate,
    String goal,
    String completionCriteria,
    int sortOrder,
    int progress,
    String sourceType
) {
}
