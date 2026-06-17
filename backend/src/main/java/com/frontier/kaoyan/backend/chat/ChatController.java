package com.frontier.kaoyan.backend.chat;

import com.frontier.kaoyan.backend.chat.api.ChatMessageResponse;
import com.frontier.kaoyan.backend.chat.api.ChatSessionResponse;
import com.frontier.kaoyan.backend.chat.api.CreateChatSessionRequest;
import com.frontier.kaoyan.backend.chat.api.AnalyzeMoodRequest;
import com.frontier.kaoyan.backend.chat.api.MoodAnalysisResponse;
import com.frontier.kaoyan.backend.chat.api.StreamChatMessageRequest;
import com.frontier.kaoyan.backend.common.api.ApiResponse;
import com.frontier.kaoyan.backend.identity.DemoIdentityService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@Validated
@RequestMapping("/chat/sessions")
public class ChatController {

    private final ChatService chatService;
    private final DemoIdentityService demoIdentityService;

    public ChatController(ChatService chatService, DemoIdentityService demoIdentityService) {
        this.chatService = chatService;
        this.demoIdentityService = demoIdentityService;
    }

    @GetMapping
    public ApiResponse<List<ChatSessionResponse>> getSessions(@RequestParam(defaultValue = ChatScene.GENERAL) String scene) {
        return ApiResponse.success(chatService.getSessions(demoIdentityService.currentUserId(), ChatScene.normalize(scene)));
    }

    @PostMapping
    public ApiResponse<ChatSessionResponse> createSession(@RequestBody(required = false) CreateChatSessionRequest request) {
        String firstQuestion = request == null ? null : request.firstQuestion();
        String scene = request == null ? ChatScene.GENERAL : ChatScene.normalize(request.scene());
        return ApiResponse.success(chatService.createSession(demoIdentityService.currentUserId(), firstQuestion, scene));
    }

    @PostMapping("/mood-analysis")
    public ApiResponse<MoodAnalysisResponse> analyzeMood(@Valid @RequestBody AnalyzeMoodRequest request) {
        return ApiResponse.success(chatService.analyzeMood(request.message()));
    }

    @GetMapping("/{sessionId}/messages")
    public ApiResponse<List<ChatMessageResponse>> getMessages(@PathVariable String sessionId, @RequestParam(defaultValue = ChatScene.GENERAL) String scene) {
        return ApiResponse.success(chatService.getMessages(demoIdentityService.currentUserId(), sessionId, ChatScene.normalize(scene)));
    }

    @DeleteMapping("/{sessionId}")
    public ApiResponse<Void> deleteSession(@PathVariable String sessionId, @RequestParam(defaultValue = ChatScene.GENERAL) String scene) {
        chatService.deleteSession(demoIdentityService.currentUserId(), sessionId, ChatScene.normalize(scene));
        return ApiResponse.successWithoutData();
    }

    @PostMapping(path = "/{sessionId}/messages/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamMessage(@PathVariable String sessionId, @Valid @RequestBody StreamChatMessageRequest request) {
        return chatService.streamMessage(
            demoIdentityService.currentUserId(),
            sessionId,
            request.message(),
            ChatScene.normalize(request.scene()),
            request.profileHint()
        );
    }
}
