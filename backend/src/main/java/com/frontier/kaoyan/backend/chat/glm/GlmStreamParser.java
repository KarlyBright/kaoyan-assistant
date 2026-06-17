package com.frontier.kaoyan.backend.chat.glm;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class GlmStreamParser {

    private final ObjectMapper objectMapper;

    public GlmStreamParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ParsedChunk parseLine(String line) {
        if (line == null || line.isBlank() || !line.startsWith("data:")) {
            return ParsedChunk.none();
        }

        String data = line.substring(5).trim();
        if (data.isEmpty()) {
            return ParsedChunk.none();
        }
        if ("[DONE]".equals(data)) {
            return ParsedChunk.done();
        }

        try {
            JsonNode root = objectMapper.readTree(data);
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                return ParsedChunk.none();
            }

            JsonNode delta = choices.get(0).path("delta");
            if (delta.isMissingNode()) {
                return ParsedChunk.none();
            }

            JsonNode content = delta.get("content");
            if (content == null || content.isNull()) {
                return ParsedChunk.none();
            }
            if (content.isTextual()) {
                String text = content.asText();
                return text.isEmpty() ? ParsedChunk.none() : ParsedChunk.content(text);
            }
            if (content.isArray()) {
                StringBuilder builder = new StringBuilder();
                for (JsonNode item : content) {
                    String text = item.path("text").asText("");
                    if (!text.isEmpty()) {
                        builder.append(text);
                    }
                }
                return builder.isEmpty() ? ParsedChunk.none() : ParsedChunk.content(builder.toString());
            }

            return ParsedChunk.none();
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Invalid GLM stream payload", exception);
        }
    }

    public record ParsedChunk(Type type, String content) {

        public static ParsedChunk none() {
            return new ParsedChunk(Type.NONE, "");
        }

        public static ParsedChunk content(String content) {
            return new ParsedChunk(Type.CONTENT, content);
        }

        public static ParsedChunk done() {
            return new ParsedChunk(Type.DONE, "");
        }
    }

    public enum Type {
        NONE,
        CONTENT,
        DONE
    }
}
