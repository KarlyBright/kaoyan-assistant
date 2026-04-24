package com.frontier.kaoyan.backend.studyplan.api;

import java.util.List;

public record WeeklyPlanResponse(
    String id,
    String phaseId,
    int weekIndex,
    String weekLabel,
    String startDate,
    String endDate,
    String goal,
    String focus,
    String summary,
    List<String> focusSubjects,
    String subjectDistribution,
    int progress,
    String status,
    List<WeeklyPlanDayResponse> dailyPlan
) {
}
