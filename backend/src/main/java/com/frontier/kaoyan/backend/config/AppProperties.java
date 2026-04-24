package com.frontier.kaoyan.backend.config;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private final Cors cors = new Cors();
    private final Identity identity = new Identity();
    private final Ai ai = new Ai();

    public Cors getCors() {
        return cors;
    }

    public Identity getIdentity() {
        return identity;
    }

    public Ai getAi() {
        return ai;
    }

    public static class Cors {
        private String allowedOrigin = "http://localhost:5173";

        public String getAllowedOrigin() {
            return allowedOrigin;
        }

        public void setAllowedOrigin(String allowedOrigin) {
            this.allowedOrigin = allowedOrigin;
        }
    }

    public static class Identity {
        private String demoUserId = "demo-user";
        private String demoNickname = "Demo User";

        public String getDemoUserId() {
            return demoUserId;
        }

        public void setDemoUserId(String demoUserId) {
            this.demoUserId = demoUserId;
        }

        public String getDemoNickname() {
            return demoNickname;
        }

        public void setDemoNickname(String demoNickname) {
            this.demoNickname = demoNickname;
        }
    }

    public static class Ai {
        private boolean enabled;
        private String defaultProvider = "glm";
        private long timeoutMs = 60000L;
        private int maxHistoryMessages = 20;
        private String systemPrompt = "你是考研学习助手，请使用清晰、诚实、结构化的中文回答，优先提供可执行建议，不要夸大结论。";
        private final Map<String, Provider> providers = new LinkedHashMap<>();

        public Ai() {
            Provider glm = new Provider();
            glm.setBaseUrl("https://open.bigmodel.cn/api/paas/v4");
            glm.setModelName("glm-4-flash");
            providers.put("glm", glm);

            Provider openai = new Provider();
            openai.setBaseUrl("https://api.openai.com/v1");
            openai.setModelName("gpt-4o-mini");
            providers.put("openai", openai);
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getDefaultProvider() {
            return defaultProvider;
        }

        public void setDefaultProvider(String defaultProvider) {
            this.defaultProvider = defaultProvider;
        }

        public long getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(long timeoutMs) {
            this.timeoutMs = timeoutMs;
        }

        public int getMaxHistoryMessages() {
            return maxHistoryMessages;
        }

        public void setMaxHistoryMessages(int maxHistoryMessages) {
            this.maxHistoryMessages = maxHistoryMessages;
        }

        public String getSystemPrompt() {
            return systemPrompt;
        }

        public void setSystemPrompt(String systemPrompt) {
            this.systemPrompt = systemPrompt;
        }

        public Map<String, Provider> getProviders() {
            return providers;
        }

        public String resolveDefaultProvider() {
            return normalizeProviderName(defaultProvider);
        }

        public String resolveActiveProvider() {
            String preferredProvider = resolveDefaultProvider();
            if (isProviderConfigured(preferredProvider)) {
                return preferredProvider;
            }

            return providers.entrySet().stream()
                .filter(entry -> entry.getValue() != null && entry.getValue().hasApiKey())
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(preferredProvider);
        }

        public Provider getProvider(String providerName) {
            return providers.get(normalizeProviderName(providerName));
        }

        public boolean isProviderConfigured(String providerName) {
            Provider provider = getProvider(providerName);
            return provider != null && provider.hasApiKey();
        }

        private String normalizeProviderName(String providerName) {
            if (providerName == null || providerName.isBlank()) {
                return "glm";
            }
            return providerName.trim().toLowerCase(Locale.ROOT);
        }

        public static class Provider {
            private String apiKey = "";
            private String baseUrl = "";
            private String modelName = "";

            public boolean hasApiKey() {
                return apiKey != null && !apiKey.isBlank();
            }

            public String getApiKey() {
                return apiKey;
            }

            public void setApiKey(String apiKey) {
                this.apiKey = apiKey;
            }

            public String getBaseUrl() {
                return baseUrl;
            }

            public void setBaseUrl(String baseUrl) {
                this.baseUrl = baseUrl;
            }

            public String getModelName() {
                return modelName;
            }

            public void setModelName(String modelName) {
                this.modelName = modelName;
            }
        }
    }
}
