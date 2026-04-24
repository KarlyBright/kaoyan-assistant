package com.frontier.kaoyan.backend.chat.api;

import java.util.List;

public record SuggestedWeekPayload(
    String title,
    String goal,
    String focus,
    List<String> tasks,
    List<SuggestedDayPayload> dailyPlan
) {
}
