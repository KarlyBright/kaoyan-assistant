package com.frontier.kaoyan.backend.chat.api;

import java.util.List;

public record SuggestedPhasePayload(
    String title,
    String startDate,
    String endDate,
    String goal,
    List<String> checklist
) {
}
