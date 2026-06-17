package com.frontier.kaoyan.backend.chat.openai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.frontier.kaoyan.backend.chat.AbstractOpenAiCompatibleChatResponder;
import com.frontier.kaoyan.backend.chat.glm.GlmStreamParser;
import com.frontier.kaoyan.backend.config.AppProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "app.ai", name = "enabled", havingValue = "true")
public class OpenAiChatResponder extends AbstractOpenAiCompatibleChatResponder {

    public OpenAiChatResponder(AppProperties appProperties, ObjectMapper objectMapper, GlmStreamParser streamParser) {
        super(appProperties, objectMapper, streamParser);
    }

    @Override
    public String providerName() {
        return "openai";
    }

    @Override
    protected String missingConfigurationMessage() {
        return "OpenAI API is not configured";
    }

    @Override
    protected String errorCodePrefix() {
        return "OPENAI";
    }
}
