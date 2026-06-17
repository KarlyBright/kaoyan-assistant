package com.frontier.kaoyan.backend.chat.api;

public record ChatStructuredPayloadResponse(
    CandidateProfilePayload candidateProfile,
    PlanSuggestionPayload planSuggestion,
    ReviewSummaryPayload reviewSummary
) {
}
