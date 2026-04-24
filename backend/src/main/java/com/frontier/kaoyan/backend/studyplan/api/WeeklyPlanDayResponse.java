package com.frontier.kaoyan.backend.studyplan.api;

import java.util.List;

public record WeeklyPlanDayResponse(
    String dayLabel,
    String focus,
    List<String> tasks
) {
}
