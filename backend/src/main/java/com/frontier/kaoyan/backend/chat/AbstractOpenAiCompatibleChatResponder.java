package com.frontier.kaoyan.backend.chat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.frontier.kaoyan.backend.chat.api.PlanSuggestionPayload;
import com.frontier.kaoyan.backend.chat.glm.GlmStreamParser;
import com.frontier.kaoyan.backend.config.AppProperties;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;

public abstract class AbstractOpenAiCompatibleChatResponder implements ProviderChatResponder {

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final GlmStreamParser streamParser;
    private final HttpClient httpClient;

    protected AbstractOpenAiCompatibleChatResponder(
        AppProperties appProperties,
        ObjectMapper objectMapper,
        GlmStreamParser streamParser
    ) {
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.streamParser = streamParser;
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(appProperties.getAi().getTimeoutMs()))
            .build();
    }

    protected abstract String missingConfigurationMessage();

    protected abstract String errorCodePrefix();

    @Override
    public void streamReply(ChatRequest request, java.util.function.Consumer<String> onChunk) {
        AppProperties.Ai.Provider provider = requireConfiguredProvider();
        List<ChatCompletionMessage> messages = buildMessages(request.messages());
        ChatCompletionRequest chatRequest = new ChatCompletionRequest(provider.getModelName(), messages, true);
        HttpRequest httpRequest = buildHttpRequest(provider, chatRequest);

        try {
            HttpResponse<InputStream> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw toHttpError(response);
            }
            consumeStream(response.body(), onChunk);
        } catch (ChatResponderException exception) {
            throw exception;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ChatResponderException(
                providerName().toUpperCase() + " request was interrupted",
                errorCodePrefix() + "_INTERRUPTED",
                true,
                HttpStatus.BAD_GATEWAY.value(),
                exception
            );
        } catch (IOException exception) {
            log().warn("{}_stream_io_failure sessionId={} userId={}", providerName(), request.sessionId(), request.userId(), exception);
            throw new ChatResponderException(
                providerName().toUpperCase() + " request failed",
                errorCodePrefix() + "_IO_FAILED",
                true,
                HttpStatus.BAD_GATEWAY.value(),
                exception
            );
        } catch (RuntimeException exception) {
            log().warn("{}_stream_runtime_failure sessionId={} userId={}", providerName(), request.sessionId(), request.userId(), exception);
            throw new ChatResponderException(
                providerName().toUpperCase() + " request failed",
                errorCodePrefix() + "_RUNTIME_FAILED",
                true,
                HttpStatus.BAD_GATEWAY.value(),
                exception
            );
        }
    }

    @Override
    public ChatIntentAnalysis analyzeIntent(IntentRequest request) {
        AppProperties.Ai.Provider provider = optionalConfiguredProvider();
        if (provider == null) {
            return null;
        }

        String prompt = buildIntentPrompt(request);

        List<ChatCompletionMessage> messages = List.of(
            new ChatCompletionMessage("system", "你是考研产品里的意图分类器。你只负责判断最近一轮用户消息是否需要触发界面卡片。你必须基于上下文语义理解，不能只看关键词。输出必须是 JSON，且只能包含 candidateProfile、planSuggestion、reviewSummary 三个布尔字段。判断要保守，只有用户明确需要对应卡片时才返回 true。"),
            new ChatCompletionMessage("user", prompt)
        );
        log().info("{}_intent_prompt scene={} prompt={}", providerName(), request.scene(), prompt);

        try {
            HttpResponse<String> response = httpClient.send(
                buildHttpRequest(provider, new ChatCompletionRequest(provider.getModelName(), messages, false)),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log().warn("{}_intent_http_failure scene={} statusCode={}", providerName(), request.scene(), response.statusCode());
                return null;
            }
            String rawContent = extractAssistantContent(response.body());
            log().info("{}_intent_raw_response scene={} rawContent={}", providerName(), request.scene(), rawContent);
            return parseIntentAnalysis(rawContent);
        } catch (Exception exception) {
            log().warn("{}_intent_analysis_failed scene={}", providerName(), request.scene(), exception);
            return null;
        }
    }

@Override
    public String analyzeMood(String message) {
        AppProperties.Ai.Provider provider = optionalConfiguredProvider();
        if (provider == null) {
            log().warn("{}_mood_analysis_skipped provider_not_configured", providerName());
            return null;
        }

        List<ChatCompletionMessage> messages = List.of(
            new ChatCompletionMessage("system", "你是情绪分类器。你只做识别，不做安慰。请基于用户原话判断其当前主情绪，只能在 happy、neutral、confused、anxious、stressed 这五个值里选一个。它们在界面上分别对应：开心、平静、困惑、焦虑、压力大。不要输出解释，不要补充标签，不要编造细节。只返回 JSON，格式固定为 {\"moodType\":\"neutral\"}。"),
            new ChatCompletionMessage("user", message == null ? "" : message.trim())
        );

        try {
            log().info("{}_mood_analysis_call message={}", providerName(), message);
            HttpResponse<String> response = httpClient.send(
                buildHttpRequest(provider, new ChatCompletionRequest(provider.getModelName(), messages, false)),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log().warn("{}_mood_analysis_http_failure statusCode={}", providerName(), response.statusCode());
                return null;
            }
            String rawContent = extractAssistantContent(response.body());
            if (rawContent == null || rawContent.isBlank()) {
                log().warn("{}_mood_analysis_empty_response", providerName());
                return null;
            }
            log().info("{}_mood_analysis_raw_response {}", providerName(), rawContent);
            return parseMoodType(rawContent);
        } catch (Exception exception) {
            log().warn("{}_mood_analysis_failed", providerName(), exception.getMessage());
            return null;
        }
    }

    @Override
    public PlanSuggestionPayload generatePlanSuggestion(PlanSuggestionRequest request) {
        AppProperties.Ai.Provider provider = optionalConfiguredProvider();
        if (provider == null) {
            log().warn("{}_plan_suggestion_skipped reason=provider_not_configured", providerName());
            return null;
        }

        String systemPrompt = "你是考研学习规划 JSON 生成器。只返回合法 JSON，不要输出解释、markdown、代码块。只能使用已确认参数，不要出现未给定科目。请生成阶段计划和未来四周周计划；每周必须包含周一到周日 dailyPlan，每周 tasks 按实际情况生成 2-4 条；dailyPlan 中每天输出 3-5 条任务。若用户明确提到薄弱科目，可以适当提高该科比重，但不要把一整天几乎都安排给同一个科目，每天仍要保持科目之间的基本平衡。注意时间分配，除非用户明确提出特殊要求，否则单个科目在一天内占用的学习时长不要过多。日计划尽量具体到章节、知识点、题型、练习范围、整理动作或复盘动作。JSON 结构固定为 {\"targetSchool\":\"string\",\"targetMajor\":\"string\",\"currentProgress\":\"string\",\"dailyHours\":0,\"examDate\":\"YYYY-MM-DD\",\"examSubjects\":[\"string\"],\"globalPlan\":[\"string\",\"string\",\"string\"],\"suggestedPhases\":[{\"title\":\"string\",\"startDate\":\"YYYY-MM-DD\",\"endDate\":\"YYYY-MM-DD\",\"goal\":\"string\",\"checklist\":[\"string\",\"string\",\"string\"]}],\"futureWeeks\":[{\"title\":\"第1周\",\"goal\":\"string\",\"focus\":\"string\",\"tasks\":[\"string\",\"string\"],\"dailyPlan\":[{\"dayLabel\":\"周一\",\"focus\":\"string\",\"tasks\":[\"string\"]}]}]}";
        List<ChatCompletionMessage> messages = List.of(
            new ChatCompletionMessage("system", systemPrompt),
            new ChatCompletionMessage("user", buildPlanSuggestionPrompt(request))
        );

        for (int attempt = 1; attempt <= 2; attempt += 1) {
            try {
                HttpResponse<String> response = httpClient.send(
                    buildHttpRequest(provider, new ChatCompletionRequest(provider.getModelName(), messages, false)),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
                );
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    log().warn("{}_plan_suggestion_http_failure attempt={} statusCode={}", providerName(), attempt, response.statusCode());
                    return null;
                }

                String rawContent = extractAssistantContent(response.body());
                if (rawContent == null || rawContent.isBlank()) {
                    log().warn("{}_plan_suggestion_empty_response attempt={}", providerName(), attempt);
                    if (attempt == 2) {
                        return null;
                    }
                    continue;
                }
                String normalizedJson = normalizeJsonBlock(rawContent);
                log().info("{}_plan_suggestion_raw_response attempt={} rawContent={}", providerName(), attempt, rawContent);
                return objectMapper.readValue(normalizedJson, PlanSuggestionPayload.class);
            } catch (JsonProcessingException exception) {
                log().warn("{}_plan_suggestion_parse_failed attempt={} message={}", providerName(), attempt, exception.getOriginalMessage(), exception);
                return null;
            } catch (IOException exception) {
                log().warn("{}_plan_suggestion_io_failed attempt={} message={}", providerName(), attempt, exception.getMessage(), exception);
                if (attempt == 2) {
                    return null;
                }
            } catch (Exception exception) {
                log().warn("{}_plan_suggestion_failed reason={} message={}", providerName(), exception.getClass().getSimpleName(), exception.getMessage(), exception);
                return null;
            }
        }
        return null;
    }

    private AppProperties.Ai.Provider requireConfiguredProvider() {
        AppProperties.Ai.Provider provider = optionalConfiguredProvider();
        if (provider == null || provider.getApiKey().isBlank()) {
            throw new ChatResponderException(
                missingConfigurationMessage(),
                errorCodePrefix() + "_NOT_CONFIGURED",
                false,
                HttpStatus.INTERNAL_SERVER_ERROR.value()
            );
        }
        return provider;
    }

    private AppProperties.Ai.Provider optionalConfiguredProvider() {
        AppProperties.Ai.Provider provider = appProperties.getAi().getProvider(providerName());
        if (provider == null || provider.getApiKey().isBlank()) {
            return null;
        }
        return provider;
    }

    private HttpRequest buildHttpRequest(AppProperties.Ai.Provider provider, ChatCompletionRequest request) {
        try {
            String body = objectMapper.writeValueAsString(request);
            return HttpRequest.newBuilder(resolveCompletionsUri(provider.getBaseUrl()))
                .timeout(Duration.ofMillis(appProperties.getAi().getTimeoutMs()))
                .header("Authorization", "Bearer " + provider.getApiKey())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        } catch (IOException exception) {
            throw new ChatResponderException(
                providerName().toUpperCase() + " request failed",
                errorCodePrefix() + "_REQUEST_BUILD_FAILED",
                false,
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                exception
            );
        }
    }

    private void consumeStream(InputStream inputStream, java.util.function.Consumer<String> onChunk) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                GlmStreamParser.ParsedChunk parsedChunk = streamParser.parseLine(line);
                if (parsedChunk.type() == GlmStreamParser.Type.DONE) {
                    return;
                }
                if (parsedChunk.type() == GlmStreamParser.Type.CONTENT) {
                    onChunk.accept(parsedChunk.content());
                }
            }
        }
    }

    private ChatResponderException toHttpError(HttpResponse<InputStream> response) throws IOException {
        String body = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
        String message = extractErrorMessage(body);
        boolean retryable = response.statusCode() >= 500 || response.statusCode() == HttpStatus.TOO_MANY_REQUESTS.value();
        return new ChatResponderException(
            message,
            errorCodePrefix() + "_HTTP_" + response.statusCode(),
            retryable,
            response.statusCode()
        );
    }

    private String extractErrorMessage(String body) {
        if (body == null || body.isBlank()) {
            return providerName().toUpperCase() + " request failed";
        }

        try {
            JsonNode root = objectMapper.readTree(body);
            String errorMessage = root.path("error").path("message").asText("");
            if (!errorMessage.isBlank()) {
                return errorMessage;
            }
            String message = root.path("message").asText("");
            if (!message.isBlank()) {
                return message;
            }
        } catch (IOException ignored) {
            return body;
        }
        return providerName().toUpperCase() + " request failed";
    }

    private String extractAssistantContent(String body) throws IOException {
        JsonNode root = objectMapper.readTree(body);
        JsonNode contentNode = root.path("choices").path(0).path("message").path("content");
        if (contentNode.isMissingNode() || contentNode.isNull()) {
            return "";
        }
        if (contentNode.isTextual()) {
            return contentNode.asText("");
        }
        if (contentNode.isArray()) {
            StringBuilder builder = new StringBuilder();
            for (JsonNode item : contentNode) {
                if (item.isTextual()) {
                    builder.append(item.asText(""));
                } else if (item.isObject() && "text".equals(item.path("type").asText(""))) {
                    builder.append(item.path("text").asText(""));
                }
            }
            return builder.toString();
        }
        return contentNode.toString();
    }

    private ChatIntentAnalysis parseIntentAnalysis(String rawContent) throws IOException {
        JsonNode node = objectMapper.readTree(normalizeJsonBlock(rawContent));
        return new ChatIntentAnalysis(
            node.path("candidateProfile").asBoolean(false),
            node.path("planSuggestion").asBoolean(false),
            node.path("reviewSummary").asBoolean(false)
        );
    }

    private String parseMoodType(String rawContent) throws IOException {
        JsonNode node = objectMapper.readTree(normalizeJsonBlock(rawContent));
        return node.path("moodType").asText("neutral");
    }

    private String buildIntentPrompt(IntentRequest request) {
        StringBuilder builder = new StringBuilder();
        builder.append("请判断最近一轮用户消息是否需要触发界面卡片。\n");
        builder.append("场景: ").append(request.scene()).append('\n');
        builder.append("卡片定义:\n");
        builder.append("- candidateProfile: 用户在确认、补充、表达目标院校或目标专业，适合展示目标院校确认。\n");
        builder.append("- planSuggestion: 用户在请求备考计划、学习规划、阶段安排、怎么学，适合展示初步计划。\n");
        builder.append("- reviewSummary: 用户在请求复盘、总结、评价、分析学习执行情况，适合展示智能复盘。\n");
        builder.append("规则: 结合上下文语义判断；不要因为随口提到学校、计划、复盘几个字就触发；可以多选，但只有在最新需求确实同时需要多个卡片时才多选。\n");
        builder.append("只返回 JSON，例如 {\"candidateProfile\":false,\"planSuggestion\":true,\"reviewSummary\":false}\n");
        builder.append("最近对话:\n");
        List<ConversationMessage> messages = request.messages();
        int startIndex = Math.max(0, messages.size() - 8);
        for (int index = startIndex; index < messages.size(); index += 1) {
            ConversationMessage message = messages.get(index);
            builder.append(message.role()).append(": ").append(message.content()).append('\n');
        }
        return builder.toString();
    }

    private String buildPlanSuggestionPrompt(PlanSuggestionRequest request) {
        return "请基于已确认参数生成学习规划 JSON。\n"
            + "要求:\n"
            + "1. 只使用已确认参数和本轮问题。\n"
            + "2. 输出阶段计划和未来四周周计划。\n"
            + "3. 每阶段 checklist 固定 3 条；每周 tasks 按实际情况生成 2-4 条；dailyPlan 固定周一到周日 7 天，且每天输出 3-5 条任务。\n"
            + "4. 如果用户问题里明确提到薄弱科目，可以适当提高该科比重，但不要把一整天几乎都安排给同一个科目；每天仍要保持科目之间的基本平衡。\n"
            + "5. 注意时间分配，除非用户明确提出特殊要求，否则单个科目在一天内占用的学习时长不要过多。\n"
            + "6. 周计划写本周推进目标、范围、预期完成状态；日计划要具体可执行。\n"
            + "7. 只返回 JSON。\n\n"
            + "用户本轮问题:\n"
            + request.userMessage() + "\n\n"
            + "已确认参数与约束:\n"
            + request.context();
    }

    private List<ChatCompletionMessage> buildMessages(List<ConversationMessage> conversationMessages) {
        List<ConversationMessage> trimmedMessages = conversationMessages;
        int maxHistoryMessages = appProperties.getAi().getMaxHistoryMessages();
        if (maxHistoryMessages > 0 && conversationMessages.size() > maxHistoryMessages) {
            trimmedMessages = conversationMessages.subList(conversationMessages.size() - maxHistoryMessages, conversationMessages.size());
        }

        java.util.ArrayList<ChatCompletionMessage> messages = new java.util.ArrayList<>();
        if (!appProperties.getAi().getSystemPrompt().isBlank()) {
            messages.add(new ChatCompletionMessage("system", appProperties.getAi().getSystemPrompt()));
        }
        messages.addAll(trimmedMessages.stream()
            .filter(message -> !message.content().isBlank())
            .map(message -> new ChatCompletionMessage(message.role(), message.content()))
            .collect(Collectors.toList()));
        return messages;
    }

    private URI resolveCompletionsUri(String baseUrl) {
        String normalizedBaseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return URI.create(normalizedBaseUrl + "/chat/completions");
    }

    private String normalizeJsonBlock(String rawContent) {
        String normalized = rawContent == null ? "" : rawContent.trim();
        if (normalized.startsWith("```")) {
            int firstLineBreak = normalized.indexOf('\n');
            int closingFence = normalized.lastIndexOf("```");
            if (firstLineBreak >= 0 && closingFence > firstLineBreak) {
                normalized = normalized.substring(firstLineBreak + 1, closingFence).trim();
            }
        }
        int objectStart = normalized.indexOf('{');
        int objectEnd = normalized.lastIndexOf('}');
        if (objectStart >= 0 && objectEnd > objectStart) {
            normalized = normalized.substring(objectStart, objectEnd + 1);
        }
        return normalized;
    }

    private Logger log() {
        return LoggerFactory.getLogger(getClass());
    }
}
