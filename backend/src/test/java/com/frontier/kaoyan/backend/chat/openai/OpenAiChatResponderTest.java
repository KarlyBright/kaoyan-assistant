package com.frontier.kaoyan.backend.chat.openai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.frontier.kaoyan.backend.chat.ChatResponder;
import com.frontier.kaoyan.backend.chat.ChatResponderException;
import com.frontier.kaoyan.backend.chat.glm.GlmStreamParser;
import com.frontier.kaoyan.backend.config.AppProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class OpenAiChatResponderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer httpServer;

    @AfterEach
    void tearDown() {
        if (httpServer != null) {
            httpServer.stop(0);
        }
    }

    @Test
    void streamReplyUsesOpenAiProviderConfiguration() throws Exception {
        AtomicReference<String> authorizationHeader = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        httpServer = HttpServer.create(new InetSocketAddress(0), 0);
        httpServer.createContext("/chat/completions", new FixedResponseHandler(exchange -> {
            authorizationHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String body = "data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\" world\"}}]}\n\n"
                + "data: [DONE]\n\n";
            writeResponse(exchange, 200, body, "text/event-stream");
        }));
        httpServer.start();

        OpenAiChatResponder responder = new OpenAiChatResponder(
            buildAppProperties("http://localhost:" + httpServer.getAddress().getPort(), "openai-key"),
            objectMapper,
            new GlmStreamParser(objectMapper)
        );

        List<String> chunks = new ArrayList<>();
        responder.streamReply(
            new ChatResponder.ChatRequest("session-1", "user-1", List.of(new ChatResponder.ConversationMessage("user", "hello"))),
            chunks::add
        );

        assertThat(chunks).containsExactly("Hello", " world");
        assertThat(authorizationHeader.get()).isEqualTo("Bearer openai-key");
        JsonNode bodyJson = objectMapper.readTree(requestBody.get());
        assertThat(bodyJson.path("model").asText()).isEqualTo("gpt-test");
        assertThat(bodyJson.path("messages").get(0).path("role").asText()).isEqualTo("system");
    }

    @Test
    void streamReplyFailsWhenApiKeyMissing() {
        OpenAiChatResponder responder = new OpenAiChatResponder(
            buildAppProperties("http://localhost:9999", ""),
            objectMapper,
            new GlmStreamParser(objectMapper)
        );

        assertThatThrownBy(() -> responder.streamReply(
            new ChatResponder.ChatRequest("session-1", "user-1", List.of(new ChatResponder.ConversationMessage("user", "hello"))),
            chunk -> {
            }
        )).isInstanceOf(ChatResponderException.class)
            .hasMessage("OpenAI API is not configured");
    }

    private AppProperties buildAppProperties(String baseUrl, String apiKey) {
        AppProperties appProperties = new AppProperties();
        appProperties.getAi().setEnabled(true);
        appProperties.getAi().setDefaultProvider("openai");
        appProperties.getAi().setTimeoutMs(3000L);
        appProperties.getAi().setMaxHistoryMessages(20);
        appProperties.getAi().setSystemPrompt("测试系统提示词");
        AppProperties.Ai.Provider provider = appProperties.getAi().getProvider("openai");
        provider.setApiKey(apiKey);
        provider.setBaseUrl(baseUrl);
        provider.setModelName("gpt-test");
        return appProperties;
    }

    private static void writeResponse(HttpExchange exchange, int statusCode, String body, String contentType) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", contentType);
        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(statusCode, payload.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(payload);
        }
    }

    private record FixedResponseHandler(HttpHandler delegate) implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            delegate.handle(exchange);
        }
    }
}
