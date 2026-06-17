package com.frontier.kaoyan.backend.chat.api;

import java.util.List;

public record ReviewSummaryPayload(
    String periodLabel,
    List<ReviewDimensionPayload> dimensions,
    List<String> strengths,
    List<String> risks,
    List<String> nextSteps
) {
}
