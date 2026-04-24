package com.frontier.kaoyan.backend.chat;

import com.frontier.kaoyan.backend.chat.api.PlanSuggestionPayload;
import java.util.List;
import java.util.function.Consumer;

public interface ChatResponder {

    void streamReply(ChatRequest request, Consumer<String> onChunk);

    default ChatIntentAnalysis analyzeIntent(IntentRequest request) {
        return null;
    }

    default String analyzeMood(String message) {
        return null;
    }

    default PlanSuggestionPayload generatePlanSuggestion(PlanSuggestionRequest request) {
        return null;
    }

    record ChatRequest(
        String sessionId,
        String userId,
        List<ConversationMessage> messages
    ) {
    }

    record IntentRequest(
        String scene,
        List<ConversationMessage> messages
    ) {
    }

    record PlanSuggestionRequest(
        String userMessage,
        String context
    ) {
    }

    record ConversationMessage(
        String role,
        String content
    ) {
    }

}
