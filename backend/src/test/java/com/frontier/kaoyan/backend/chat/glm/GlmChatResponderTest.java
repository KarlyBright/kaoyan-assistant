package com.frontier.kaoyan.backend.chat.glm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.frontier.kaoyan.backend.chat.ChatResponder;
import com.frontier.kaoyan.backend.chat.ChatResponderException;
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

class GlmChatResponderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer httpServer;

    @AfterEach
    void tearDown() {
        if (httpServer != null) {
            httpServer.stop(0);
        }
    }

    @Test
    void streamReplySendsAuthHeaderAndEmitsChunks() throws Exception {
        AtomicReference<String> authorizationHeader = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        httpServer = HttpServer.create(new InetSocketAddress(0), 0);
        httpServer.createContext("/chat/completions", new FixedResponseHandler(exchange -> {
            authorizationHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String body = "data: {\"choices\":[{\"delta\":{\"content\":\"第一段\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"第二段\"}}]}\n\n"
                + "data: [DONE]\n\n";
            writeResponse(exchange, 200, body, "text/event-stream");
        }));
        httpServer.start();

        AppProperties appProperties = buildAppProperties("http://localhost:" + httpServer.getAddress().getPort(), "test-key");
        GlmChatResponder responder = new GlmChatResponder(appProperties, objectMapper, new GlmStreamParser(objectMapper));

        List<String> chunks = new ArrayList<>();
        responder.streamReply(
            new ChatResponder.ChatRequest(
                "session-1",
                "user-1",
                List.of(new ChatResponder.ConversationMessage("user", "你好"))
            ),
            chunks::add
        );

        assertThat(chunks).containsExactly("第一段", "第二段");
        assertThat(authorizationHeader.get()).isEqualTo("Bearer test-key");

        JsonNode bodyJson = objectMapper.readTree(requestBody.get());
        assertThat(bodyJson.path("model").asText()).isEqualTo("glm-test");
        assertThat(bodyJson.path("stream").asBoolean()).isTrue();
        assertThat(bodyJson.path("messages")).hasSize(2);
        assertThat(bodyJson.path("messages").get(0).path("role").asText()).isEqualTo("system");
        assertThat(bodyJson.path("messages").get(1).path("content").asText()).isEqualTo("你好");
    }

    @Test
    void streamReplyMapsHttpErrors() throws Exception {
        httpServer = HttpServer.create(new InetSocketAddress(0), 0);
        httpServer.createContext("/chat/completions", new FixedResponseHandler(exchange ->
            writeResponse(exchange, 429, "{\"error\":{\"message\":\"rate limit\"}}", "application/json")
        ));
        httpServer.start();

        AppProperties appProperties = buildAppProperties("http://localhost:" + httpServer.getAddress().getPort(), "test-key");
        GlmChatResponder responder = new GlmChatResponder(appProperties, objectMapper, new GlmStreamParser(objectMapper));

        assertThatThrownBy(() -> responder.streamReply(
            new ChatResponder.ChatRequest(
                "session-1",
                "user-1",
                List.of(new ChatResponder.ConversationMessage("user", "你好"))
            ),
            chunk -> {
            }
        )).isInstanceOf(ChatResponderException.class)
            .satisfies(exception -> {
                ChatResponderException chatResponderException = (ChatResponderException) exception;
                assertThat(chatResponderException.getStatusCode()).isEqualTo(429);
                assertThat(chatResponderException.getCode()).isEqualTo("GLM_HTTP_429");
                assertThat(chatResponderException.isRetryable()).isTrue();
            });
    }

    @Test
    void streamReplyFailsWhenApiKeyMissing() {
        AppProperties appProperties = buildAppProperties("http://localhost:9999", "");
        GlmChatResponder responder = new GlmChatResponder(appProperties, objectMapper, new GlmStreamParser(objectMapper));

        assertThatThrownBy(() -> responder.streamReply(
            new ChatResponder.ChatRequest(
                "session-1",
                "user-1",
                List.of(new ChatResponder.ConversationMessage("user", "你好"))
            ),
            chunk -> {
            }
        )).isInstanceOf(ChatResponderException.class)
            .hasMessage("GLM API is not configured");
    }

    private AppProperties buildAppProperties(String baseUrl, String apiKey) {
        AppProperties appProperties = new AppProperties();
        appProperties.getAi().setEnabled(true);
        appProperties.getAi().setDefaultProvider("glm");
        appProperties.getAi().setTimeoutMs(3000L);
        appProperties.getAi().setMaxHistoryMessages(20);
        appProperties.getAi().setSystemPrompt("测试系统提示词");
        AppProperties.Ai.Provider provider = appProperties.getAi().getProvider("glm");
        provider.setApiKey(apiKey);
        provider.setBaseUrl(baseUrl);
        provider.setModelName("glm-test");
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
