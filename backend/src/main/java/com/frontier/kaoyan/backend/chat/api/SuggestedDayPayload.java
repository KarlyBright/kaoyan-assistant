package com.frontier.kaoyan.backend.chat.api;

import java.util.List;

public record SuggestedDayPayload(
    String dayLabel,
    String focus,
    List<String> tasks
) {
}
