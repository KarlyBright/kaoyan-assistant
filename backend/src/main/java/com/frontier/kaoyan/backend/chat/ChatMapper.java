package com.frontier.kaoyan.backend.chat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.frontier.kaoyan.backend.chat.api.ChatMessageResponse;
import com.frontier.kaoyan.backend.chat.api.ChatStructuredPayloadResponse;
import com.frontier.kaoyan.backend.chat.api.ChatSessionResponse;
import org.springframework.stereotype.Component;

@Component
public class ChatMapper {

    private final ObjectMapper objectMapper;

    public ChatMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ChatSessionResponse toSessionResponse(ChatSessionEntity entity) {
        return new ChatSessionResponse(entity.getId(), entity.getTitle(), entity.getCreatedAt(), entity.getUpdatedAt());
    }

    public ChatMessageResponse toMessageResponse(ChatMessageEntity entity) {
        return toMessageResponse(entity, readStructuredPayload(entity.getStructuredPayloadJson()));
    }

    public ChatMessageResponse toMessageResponse(ChatMessageEntity entity, ChatStructuredPayloadResponse structuredPayload) {
        return new ChatMessageResponse(
            entity.getId(),
            entity.getRole().toApiValue(),
            entity.getContent(),
            entity.getTimestamp(),
            entity.getStatus().toApiValue(),
            structuredPayload
        );
    }

    public String toStructuredPayloadJson(ChatStructuredPayloadResponse structuredPayload) {
        if (structuredPayload == null) {
            return null;
        }

        try {
            return objectMapper.writeValueAsString(structuredPayload);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Failed to serialize structured payload", exception);
        }
    }

    private ChatStructuredPayloadResponse readStructuredPayload(String structuredPayloadJson) {
        if (structuredPayloadJson == null || structuredPayloadJson.isBlank()) {
            return null;
        }

        try {
            return objectMapper.readValue(structuredPayloadJson, ChatStructuredPayloadResponse.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Failed to deserialize structured payload", exception);
        }
    }
}
