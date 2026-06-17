package com.frontier.kaoyan.backend.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.frontier.kaoyan.backend.chat.api.PlanSuggestionPayload;
import com.frontier.kaoyan.backend.config.AppProperties;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RoutingChatResponderTest {

    @Mock
    private ProviderChatResponder glmResponder;

    @Mock
    private ProviderChatResponder openAiResponder;

    private AppProperties appProperties;

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        appProperties.getAi().setEnabled(true);
        appProperties.getAi().setDefaultProvider("glm");
    }

    @Test
    void streamReplyRoutesToConfiguredDefaultProvider() {
        when(glmResponder.providerName()).thenReturn("glm");
        when(openAiResponder.providerName()).thenReturn("openai");
        appProperties.getAi().getProvider("glm").setApiKey("glm-key");
        appProperties.getAi().getProvider("openai").setApiKey("openai-key");
        RoutingChatResponder routingChatResponder = new RoutingChatResponder(appProperties, List.of(glmResponder, openAiResponder));

        routingChatResponder.streamReply(
            new ChatResponder.ChatRequest("session-1", "user-1", List.of(new ChatResponder.ConversationMessage("user", "你好"))),
            chunk -> {
            }
        );

        ArgumentCaptor<ChatResponder.ChatRequest> requestCaptor = ArgumentCaptor.forClass(ChatResponder.ChatRequest.class);
        verify(glmResponder).streamReply(requestCaptor.capture(), org.mockito.ArgumentMatchers.any());
        assertThat(requestCaptor.getValue()).isEqualTo(
            new ChatResponder.ChatRequest("session-1", "user-1", List.of(new ChatResponder.ConversationMessage("user", "你好")))
        );
    }

    @Test
    void streamReplyFallsBackToConfiguredProviderWhenDefaultProviderLacksApiKey() {
        when(glmResponder.providerName()).thenReturn("glm");
        when(openAiResponder.providerName()).thenReturn("openai");
        appProperties.getAi().setDefaultProvider("glm");
        appProperties.getAi().getProvider("openai").setApiKey("openai-key");
        RoutingChatResponder routingChatResponder = new RoutingChatResponder(appProperties, List.of(glmResponder, openAiResponder));

        routingChatResponder.streamReply(
            new ChatResponder.ChatRequest("session-1", "user-1", List.of(new ChatResponder.ConversationMessage("user", "你好"))),
            chunk -> {
            }
        );

        verify(openAiResponder).streamReply(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void analyzeOperationsRouteConsistentlyToSameProvider() {
        when(glmResponder.providerName()).thenReturn("glm");
        when(openAiResponder.providerName()).thenReturn("openai");
        appProperties.getAi().getProvider("openai").setApiKey("openai-key");
        when(openAiResponder.analyzeIntent(new ChatResponder.IntentRequest("general", List.of()))).thenReturn(ChatIntentAnalysis.none());
        when(openAiResponder.analyzeMood("紧张")).thenReturn("anxious");
        PlanSuggestionPayload expected = new PlanSuggestionPayload(null, null, null, 0, null, List.of(), List.of(), List.of(), List.of());
        when(openAiResponder.generatePlanSuggestion(new ChatResponder.PlanSuggestionRequest("帮我做计划", "ctx"))).thenReturn(expected);
        appProperties.getAi().setDefaultProvider("openai");
        RoutingChatResponder routingChatResponder = new RoutingChatResponder(appProperties, List.of(glmResponder, openAiResponder));

        assertThat(routingChatResponder.analyzeIntent(new ChatResponder.IntentRequest("general", List.of()))).isEqualTo(ChatIntentAnalysis.none());
        assertThat(routingChatResponder.analyzeMood("紧张")).isEqualTo("anxious");
        assertThat(routingChatResponder.generatePlanSuggestion(new ChatResponder.PlanSuggestionRequest("帮我做计划", "ctx"))).isEqualTo(expected);
    }

    @Test
    void failsWhenEnabledProviderIsMissing() {
        when(glmResponder.providerName()).thenReturn("glm");
        appProperties.getAi().setDefaultProvider("openai");
        RoutingChatResponder routingChatResponder = new RoutingChatResponder(appProperties, List.of(glmResponder));

        assertThatThrownBy(() -> routingChatResponder.analyzeMood("hi"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("openai");
    }
}
