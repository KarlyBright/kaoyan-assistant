package com.frontier.kaoyan.backend.chat;

public record ChatIntentAnalysis(
    boolean candidateProfile,
    boolean planSuggestion,
    boolean reviewSummary
) {

    public static ChatIntentAnalysis none() {
        return new ChatIntentAnalysis(false, false, false);
    }
}
