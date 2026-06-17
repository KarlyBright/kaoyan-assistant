package com.frontier.kaoyan.backend.chat.glm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.frontier.kaoyan.backend.chat.AbstractOpenAiCompatibleChatResponder;
import com.frontier.kaoyan.backend.config.AppProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "app.ai", name = "enabled", havingValue = "true")
public class GlmChatResponder extends AbstractOpenAiCompatibleChatResponder {

    public GlmChatResponder(AppProperties appProperties, ObjectMapper objectMapper, GlmStreamParser glmStreamParser) {
        super(appProperties, objectMapper, glmStreamParser);
    }

    @Override
    public String providerName() {
        return "glm";
    }

    @Override
    protected String missingConfigurationMessage() {
        return "GLM API is not configured";
    }

    @Override
    protected String errorCodePrefix() {
        return "GLM";
    }
}
