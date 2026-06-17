package com.frontier.kaoyan.backend.chat;

import com.frontier.kaoyan.backend.chat.api.PlanSuggestionPayload;
import com.frontier.kaoyan.backend.config.AppProperties;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

@Component
@Primary
@ConditionalOnProperty(prefix = "app.ai", name = "enabled", havingValue = "true")
public class RoutingChatResponder implements ChatResponder {

    private static final Logger log = LoggerFactory.getLogger(RoutingChatResponder.class);

    private final AppProperties appProperties;
    private final Map<String, ProviderChatResponder> providerResponders;

    public RoutingChatResponder(AppProperties appProperties, List<ProviderChatResponder> providerResponders) {
        this.appProperties = appProperties;
        this.providerResponders = providerResponders.stream()
            .collect(Collectors.toUnmodifiableMap(ProviderChatResponder::providerName, responder -> responder));
    }

    @Override
    public void streamReply(ChatRequest request, Consumer<String> onChunk) {
        activeResponder().streamReply(request, onChunk);
    }

    @Override
    public ChatIntentAnalysis analyzeIntent(IntentRequest request) {
        return activeResponder().analyzeIntent(request);
    }

    @Override
    public String analyzeMood(String message) {
        String provider = appProperties.getAi().resolveActiveProvider();
        log.info("routing_mood_analyze_start activeProvider={} message={}", provider, message);
        try {
            ProviderChatResponder responder = activeResponder();
            if (responder == null) {
                log.warn("routing_mood_analyze_skipped no_responder for provider={}", provider);
                return null;
            }
            return responder.analyzeMood(message);
        } catch (Exception e) {
            log.warn("routing_mood_analyze_error provider={} error={}", provider, e.getMessage());
            return null;
        }
    }

    @Override
    public PlanSuggestionPayload generatePlanSuggestion(PlanSuggestionRequest request) {
        return activeResponder().generatePlanSuggestion(request);
    }

    private ProviderChatResponder activeResponder() {
        String provider = appProperties.getAi().resolveActiveProvider();
        ProviderChatResponder responder = providerResponders.get(provider);
        if (responder == null) {
            throw new IllegalStateException("No AI responder configured for provider: " + provider);
        }
        return responder;
    }
}
