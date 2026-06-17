package com.frontier.kaoyan.backend.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.frontier.kaoyan.backend.chat.api.ChatMessageResponse;
import com.frontier.kaoyan.backend.chat.api.ChatSessionResponse;
import com.frontier.kaoyan.backend.chat.api.ChatStreamChunkEvent;
import com.frontier.kaoyan.backend.chat.api.ChatStreamCompleteEvent;
import com.frontier.kaoyan.backend.chat.api.ChatStreamErrorEvent;
import com.frontier.kaoyan.backend.chat.api.ChatStreamStartEvent;
import com.frontier.kaoyan.backend.chat.api.CandidateProfilePayload;
import com.frontier.kaoyan.backend.chat.model.ChatMessageStatus;
import com.frontier.kaoyan.backend.chat.model.ChatRole;
import com.frontier.kaoyan.backend.common.api.ApiException;
import com.frontier.kaoyan.backend.common.support.ClockProvider;
import com.frontier.kaoyan.backend.common.support.IdGenerator;
import com.frontier.kaoyan.backend.studyplan.StudyPlanService;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock
    private ChatSessionRepository chatSessionRepository;

    @Mock
    private ChatMessageRepository chatMessageRepository;

    @Mock
    private ChatMapper chatMapper;

    @Mock
    private IdGenerator idGenerator;

    @Mock
    private ClockProvider clockProvider;

    @Mock
    private ChatResponder chatResponder;

    @Mock
    private StudyPlanService studyPlanService;

    @Mock
    private ObjectMapper objectMapper;

    private ExecutorService streamExecutor;
    private ChatService chatService;

    @BeforeEach
    void setUp() {
        streamExecutor = Executors.newSingleThreadExecutor();
        chatService = new ChatService(
            chatSessionRepository,
            chatMessageRepository,
            chatMapper,
            idGenerator,
            clockProvider,
            chatResponder,
            studyPlanService,
            streamExecutor,
            objectMapper
        );
        lenient().when(studyPlanService.buildPlanProposal(any(), any())).thenReturn(Optional.empty());
    }

    @AfterEach
    void tearDown() {
        streamExecutor.shutdownNow();
    }

    @Test
    void createSessionUsesTrimmedTitlePreview() {
        when(chatSessionRepository.save(any(ChatSessionEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(idGenerator.nextId()).thenReturn("session-1");
        when(clockProvider.now()).thenReturn(1000L);
        ChatSessionResponse expected = new ChatSessionResponse("session-1", "This is a very long ", 1000L, 1000L);
        when(chatMapper.toSessionResponse(any(ChatSessionEntity.class))).thenReturn(expected);

        ChatSessionResponse response = chatService.createSession("demo-user", "This is a very long first question that needs clipping", ChatScene.GENERAL);

        assertThat(response.id()).isEqualTo("session-1");
        assertThat(response.title()).isEqualTo("This is a very long ");
        verify(chatSessionRepository).save(any(ChatSessionEntity.class));
    }

    @Test
    void getMessagesFailsForMissingSession() {
        when(chatSessionRepository.findByIdAndUserIdAndSceneType("missing", "demo-user", ChatScene.GENERAL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> chatService.getMessages("demo-user", "missing", ChatScene.GENERAL))
            .isInstanceOf(ApiException.class)
            .hasMessage("Chat session not found");
    }

    @Test
    void deleteSessionRemovesMessagesThenSession() {
        ChatSessionEntity session = session("session-1", "demo-user", "Conversation");
        when(chatSessionRepository.findByIdAndUserIdAndSceneType("session-1", "demo-user", ChatScene.GENERAL)).thenReturn(Optional.of(session));

        chatService.deleteSession("demo-user", "session-1", ChatScene.GENERAL);

        verify(chatMessageRepository).deleteBySessionIdAndUserId("session-1", "demo-user");
        verify(chatSessionRepository).delete(session);
    }

    @Test
    void deleteSessionFailsForMissingSession() {
        when(chatSessionRepository.findByIdAndUserIdAndSceneType("missing", "demo-user", ChatScene.GENERAL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> chatService.deleteSession("demo-user", "missing", ChatScene.GENERAL))
            .isInstanceOf(ApiException.class)
            .hasMessage("Chat session not found");

        verify(chatMessageRepository, never()).deleteBySessionIdAndUserId(any(), any());
    }

    @Test
    void deleteSessionWaitsForOngoingStreamToFinish() throws Exception {
        when(chatSessionRepository.save(any(ChatSessionEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(chatMessageRepository.save(any(ChatMessageEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        ChatSessionEntity session = session("session-1", "demo-user", "Conversation");
        when(chatSessionRepository.findByIdAndUserIdAndSceneType("session-1", "demo-user", ChatScene.GENERAL)).thenReturn(Optional.of(session));
        when(idGenerator.nextId()).thenReturn("user-1", "assistant-1");
        when(clockProvider.now()).thenReturn(1000L, 2000L);
        when(chatMessageRepository.findBySessionIdAndUserIdOrderByTimestampAsc("session-1", "demo-user")).thenReturn(List.of(
            message("user-1", "session-1", "demo-user", ChatRole.USER, "这次新问题", ChatMessageStatus.COMPLETED, 1000L),
            message("assistant-1", "session-1", "demo-user", ChatRole.ASSISTANT, "", ChatMessageStatus.PENDING, 1000L)
        ));
        stubMessageMapping("user-1", "assistant-1", "这次新问题", "完成", ChatMessageStatus.COMPLETED);

        CountDownLatch streamStarted = new CountDownLatch(1);
        CountDownLatch allowStreamFinish = new CountDownLatch(1);
        doAnswer(invocation -> {
            streamStarted.countDown();
            boolean released = allowStreamFinish.await(2, TimeUnit.SECONDS);
            if (!released) {
                throw new IllegalStateException("Timed out waiting for stream completion");
            }

            @SuppressWarnings("unchecked")
            java.util.function.Consumer<String> onChunk = invocation.getArgument(1);
            onChunk.accept("完成");
            return null;
        }).when(chatResponder).streamReply(any(), any());

        SseEmitter emitter = chatService.streamMessage("demo-user", "session-1", "这次新问题", ChatScene.GENERAL, null);
        assertThat(emitter).isNotNull();
        assertThat(streamStarted.await(1, TimeUnit.SECONDS)).isTrue();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> deleteFuture = executor.submit(() -> chatService.deleteSession("demo-user", "session-1", ChatScene.GENERAL));

            verify(chatMessageRepository, never()).deleteBySessionIdAndUserId("session-1", "demo-user");

            allowStreamFinish.countDown();

            deleteFuture.get(2, TimeUnit.SECONDS);

            verify(chatMessageRepository).deleteBySessionIdAndUserId("session-1", "demo-user");
            verify(chatSessionRepository).delete(session);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void streamMessageReturnsEmitterBeforeStreamingCompletes() throws Exception {
        when(chatSessionRepository.save(any(ChatSessionEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(chatMessageRepository.save(any(ChatMessageEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        ChatSessionEntity session = session("session-1", "demo-user", "New Chat");
        when(chatSessionRepository.findByIdAndUserIdAndSceneType("session-1", "demo-user", ChatScene.GENERAL)).thenReturn(Optional.of(session));
        when(idGenerator.nextId()).thenReturn("user-1", "assistant-1");
        when(clockProvider.now()).thenReturn(1000L, 2000L);
        when(chatMessageRepository.findBySessionIdAndUserIdOrderByTimestampAsc("session-1", "demo-user")).thenReturn(List.of(
            message("user-1", "session-1", "demo-user", ChatRole.USER, "这次新问题", ChatMessageStatus.COMPLETED, 1000L),
            message("assistant-1", "session-1", "demo-user", ChatRole.ASSISTANT, "", ChatMessageStatus.PENDING, 1000L)
        ));

        CountDownLatch streamEntered = new CountDownLatch(1);
        CountDownLatch allowFinish = new CountDownLatch(1);
        doAnswer(invocation -> {
            streamEntered.countDown();
            boolean released = allowFinish.await(2, TimeUnit.SECONDS);
            if (!released) {
                throw new IllegalStateException("Timed out waiting to finish stream");
            }
            return null;
        }).when(chatResponder).streamReply(any(), any());

        SseEmitter emitter = chatService.streamMessage("demo-user", "session-1", "这次新问题", ChatScene.GENERAL, null);

        assertThat(emitter).isNotNull();
        assertThat(streamEntered.await(1, TimeUnit.SECONDS)).isTrue();
        verify(chatResponder, times(1)).streamReply(any(), any());

        allowFinish.countDown();
    }

    @Test
    void streamMessageBuildsConversationAndPreservesEventContract() throws Exception {
        when(chatSessionRepository.save(any(ChatSessionEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(chatMessageRepository.save(any(ChatMessageEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        ChatSessionEntity session = session("session-1", "demo-user", "New Chat");
        when(chatSessionRepository.findByIdAndUserIdAndSceneType("session-1", "demo-user", ChatScene.GENERAL)).thenReturn(Optional.of(session));
        when(idGenerator.nextId()).thenReturn("user-1", "assistant-1");
        when(clockProvider.now()).thenReturn(1000L, 2000L);

        when(chatMessageRepository.findBySessionIdAndUserIdOrderByTimestampAsc("session-1", "demo-user")).thenReturn(List.of(
            message("msg-old-user", "session-1", "demo-user", ChatRole.USER, "上一次问题", ChatMessageStatus.COMPLETED, 1L),
            message("msg-old-assistant", "session-1", "demo-user", ChatRole.ASSISTANT, "上一次回答", ChatMessageStatus.COMPLETED, 2L),
            message("user-1", "session-1", "demo-user", ChatRole.USER, "这次新问题", ChatMessageStatus.COMPLETED, 1000L),
            message("assistant-1", "session-1", "demo-user", ChatRole.ASSISTANT, "", ChatMessageStatus.PENDING, 1000L)
        ));

        ChatMessageResponse userResponse = response("user-1", "user", "这次新问题", 1000L);
        ChatMessageResponse assistantPendingResponse = response("assistant-1", "assistant", "", 1000L);
        ChatMessageResponse assistantCompleteResponse = response("assistant-1", "assistant", "第一段第二段", 2000L);
        when(chatMapper.toMessageResponse(any(ChatMessageEntity.class))).thenAnswer(invocation -> {
            ChatMessageEntity entity = invocation.getArgument(0);
            if ("user-1".equals(entity.getId())) {
                return userResponse;
            }
            if ("assistant-1".equals(entity.getId()) && entity.getStatus() == ChatMessageStatus.COMPLETED) {
                return assistantCompleteResponse;
            }
            return assistantPendingResponse;
        });

        ArgumentCaptor<ChatResponder.ChatRequest> requestCaptor = ArgumentCaptor.forClass(ChatResponder.ChatRequest.class);
        RecordingEmitter emitter = new RecordingEmitter();
        chatService = new TestChatService(streamExecutor, emitter);

        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            java.util.function.Consumer<String> onChunk = invocation.getArgument(1);
            onChunk.accept("第一段");
            onChunk.accept("第二段");
            return null;
        }).when(chatResponder).streamReply(requestCaptor.capture(), any());

        chatService.streamMessage("demo-user", "session-1", "这次新问题", ChatScene.GENERAL, null);
        assertThat(emitter.awaitCompletion(2, TimeUnit.SECONDS)).isTrue();

        ChatResponder.ChatRequest request = requestCaptor.getValue();
        assertThat(request.messages()).extracting(ChatResponder.ConversationMessage::role)
            .containsExactly("user", "assistant", "user");
        assertThat(request.messages()).extracting(ChatResponder.ConversationMessage::content)
            .containsExactly("上一次问题", "上一次回答", "这次新问题");

        assertThat(emitter.events()).hasSize(4);
        assertThat(emitter.events().get(0).eventName()).isEqualTo("start");
        assertThat(emitter.events().get(0).payload()).isEqualTo(new ChatStreamStartEvent("session-1", userResponse, assistantPendingResponse, null));
        assertThat(emitter.events().get(1).eventName()).isEqualTo("chunk");
        assertThat(emitter.events().get(1).payload()).isEqualTo(new ChatStreamChunkEvent("assistant-1", 0, "第一段"));
        assertThat(emitter.events().get(2).eventName()).isEqualTo("chunk");
        assertThat(emitter.events().get(2).payload()).isEqualTo(new ChatStreamChunkEvent("assistant-1", 1, "第二段"));
        assertThat(emitter.events().get(3).eventName()).isEqualTo("complete");
        assertThat(emitter.events().get(3).payload()).isEqualTo(new ChatStreamCompleteEvent("session-1", assistantCompleteResponse, null));

        ArgumentCaptor<ChatMessageEntity> messageCaptor = ArgumentCaptor.forClass(ChatMessageEntity.class);
        verify(chatMessageRepository, atLeastOnce()).save(messageCaptor.capture());
        assertThat(messageCaptor.getAllValues()).anySatisfy(saved -> {
            if ("assistant-1".equals(saved.getId()) && saved.getStatus() == ChatMessageStatus.COMPLETED) {
                assertThat(saved.getContent()).isEqualTo("第一段第二段");
            }
        });
    }

    @Test
    void streamMessageFallsBackWhenIntentAnalysisReturnsNull() throws Exception {
        when(chatSessionRepository.save(any(ChatSessionEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(chatMessageRepository.save(any(ChatMessageEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        ChatSessionEntity session = session("session-1", "demo-user", "New Chat");
        when(chatSessionRepository.findByIdAndUserIdAndSceneType("session-1", "demo-user", ChatScene.GENERAL)).thenReturn(Optional.of(session));
        when(idGenerator.nextId()).thenReturn("user-1", "assistant-1");
        when(clockProvider.now()).thenReturn(1000L, 2000L);
        when(chatMessageRepository.findBySessionIdAndUserIdOrderByTimestampAsc("session-1", "demo-user")).thenReturn(List.of(
            message("user-1", "session-1", "demo-user", ChatRole.USER, "请帮我做一个复习计划", ChatMessageStatus.COMPLETED, 1000L),
            message("assistant-1", "session-1", "demo-user", ChatRole.ASSISTANT, "", ChatMessageStatus.PENDING, 1000L)
        ));
        stubMessageMapping("user-1", "assistant-1", "请帮我做一个复习计划", "先从这周安排开始", ChatMessageStatus.COMPLETED);

        when(chatResponder.analyzeIntent(any())).thenReturn(null);

        RecordingEmitter emitter = new RecordingEmitter();
        chatService = new TestChatService(streamExecutor, emitter);

        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            java.util.function.Consumer<String> onChunk = invocation.getArgument(1);
            onChunk.accept("先从这周安排开始");
            return null;
        }).when(chatResponder).streamReply(any(), any());

        chatService.streamMessage("demo-user", "session-1", "请帮我做一个复习计划", ChatScene.GENERAL, null);
        assertThat(emitter.awaitCompletion(2, TimeUnit.SECONDS)).isTrue();

        assertThat(emitter.events()).isNotEmpty();
        assertThat(emitter.events().get(0).eventName()).isEqualTo("start");
        assertThat(emitter.events().get(emitter.events().size() - 1).eventName()).isEqualTo("complete");
    }

    @Test
    void streamMessageFailureMarksAssistantFailedAndEmitsErrorEvent() throws Exception {
        when(chatSessionRepository.save(any(ChatSessionEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(chatMessageRepository.save(any(ChatMessageEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        ChatSessionEntity session = session("session-1", "demo-user", "New Chat");
        when(chatSessionRepository.findByIdAndUserIdAndSceneType("session-1", "demo-user", ChatScene.GENERAL)).thenReturn(Optional.of(session));
        when(idGenerator.nextId()).thenReturn("user-1", "assistant-1");
        when(clockProvider.now()).thenReturn(1000L, 2000L);

        when(chatMessageRepository.findBySessionIdAndUserIdOrderByTimestampAsc("session-1", "demo-user"))
            .thenReturn(List.of(
                message("user-1", "session-1", "demo-user", ChatRole.USER, "这次新问题", ChatMessageStatus.COMPLETED, 1000L),
                message("assistant-1", "session-1", "demo-user", ChatRole.ASSISTANT, "", ChatMessageStatus.PENDING, 1000L)
            ))
            .thenReturn(List.of(
                message("user-1", "session-1", "demo-user", ChatRole.USER, "这次新问题", ChatMessageStatus.COMPLETED, 1000L),
                message("assistant-1", "session-1", "demo-user", ChatRole.ASSISTANT, "", ChatMessageStatus.PENDING, 1000L)
            ));

        ChatMessageResponse userResponse = response("user-1", "user", "这次新问题", 1000L);
        ChatMessageResponse assistantPendingResponse = response("assistant-1", "assistant", "", 1000L);
        ChatMessageResponse assistantFailedResponse = response("assistant-1", "assistant", "", 2000L);
        when(chatMapper.toMessageResponse(any(ChatMessageEntity.class))).thenAnswer(invocation -> {
            ChatMessageEntity entity = invocation.getArgument(0);
            if ("user-1".equals(entity.getId())) {
                return userResponse;
            }
            if (entity.getStatus() == ChatMessageStatus.FAILED) {
                return assistantFailedResponse;
            }
            return assistantPendingResponse;
        });

        RecordingEmitter emitter = new RecordingEmitter();
        chatService = new TestChatService(streamExecutor, emitter);

        doAnswer(invocation -> {
            throw new ChatResponderException("GLM request failed", "GLM_HTTP_429", true, 429);
        }).when(chatResponder).streamReply(any(), any());

        chatService.streamMessage("demo-user", "session-1", "这次新问题", ChatScene.GENERAL, null);
        assertThat(emitter.awaitCompletion(2, TimeUnit.SECONDS)).isTrue();

        assertThat(emitter.events()).hasSize(2);
        assertThat(emitter.events().get(0).eventName()).isEqualTo("start");
        assertThat(emitter.events().get(0).payload()).isEqualTo(new ChatStreamStartEvent("session-1", userResponse, assistantPendingResponse, null));
        assertThat(emitter.events().get(1).eventName()).isEqualTo("error");
        assertThat(emitter.events().get(1).payload()).isEqualTo(new ChatStreamErrorEvent(
            "session-1",
            assistantFailedResponse,
            "GLM request failed",
            "GLM_HTTP_429",
            true,
            429,
            null
        ));

        ArgumentCaptor<ChatMessageEntity> messageCaptor = ArgumentCaptor.forClass(ChatMessageEntity.class);
        verify(chatMessageRepository, atLeastOnce()).save(messageCaptor.capture());
        assertThat(messageCaptor.getAllValues()).anySatisfy(saved -> {
            if ("assistant-1".equals(saved.getId())) {
                assertThat(saved.getStatus()).isEqualTo(ChatMessageStatus.FAILED);
            }
        });
    }

    @Test
    void streamMessageEmitsCandidateProfilePayloadWhenProfileCanBeExtracted() throws Exception {
        when(chatSessionRepository.save(any(ChatSessionEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(chatMessageRepository.save(any(ChatMessageEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        ChatSessionEntity session = session("session-1", "demo-user", "New Chat");
        when(chatSessionRepository.findByIdAndUserIdAndSceneType("session-1", "demo-user", ChatScene.GENERAL)).thenReturn(Optional.of(session));
        when(idGenerator.nextId()).thenReturn("user-1", "assistant-1");
        when(clockProvider.now()).thenReturn(1000L, 2000L);
        when(chatMessageRepository.findBySessionIdAndUserIdOrderByTimestampAsc("session-1", "demo-user")).thenReturn(List.of(
            message("user-1", "session-1", "demo-user", ChatRole.USER, "帮我看看报考南京大学计算机专业", ChatMessageStatus.COMPLETED, 1000L),
            message("assistant-1", "session-1", "demo-user", ChatRole.ASSISTANT, "", ChatMessageStatus.PENDING, 1000L)
        ));
        stubMessageMapping("user-1", "assistant-1", "帮我看看报考南京大学计算机专业", "可以，我先帮你确认目标信息", ChatMessageStatus.COMPLETED);
        when(studyPlanService.buildCandidateProfile(any(), any()))
            .thenReturn(Optional.of(new StudyPlanService.PlanCandidateProfile("南京大学", "计算机专业", List.of())));

        RecordingEmitter emitter = new RecordingEmitter();
        chatService = new TestChatService(streamExecutor, emitter);

        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            java.util.function.Consumer<String> onChunk = invocation.getArgument(1);
            onChunk.accept("可以，我先帮你确认目标信息");
            return null;
        }).when(chatResponder).streamReply(any(), any());

        chatService.streamMessage("demo-user", "session-1", "帮我看看报考南京大学计算机专业", ChatScene.GENERAL, null);
        assertThat(emitter.awaitCompletion(2, TimeUnit.SECONDS)).isTrue();

        ChatStreamStartEvent startEvent = (ChatStreamStartEvent) emitter.events().get(0).payload();
        ChatStreamCompleteEvent completeEvent = (ChatStreamCompleteEvent) emitter.events().get(emitter.events().size() - 1).payload();
        assertThat(startEvent.structuredPayload()).isNotNull();
        assertThat(startEvent.structuredPayload().candidateProfile()).isEqualTo(new CandidateProfilePayload("南京大学", "计算机专业", List.of()));
        assertThat(completeEvent.structuredPayload()).isNotNull();
        assertThat(completeEvent.structuredPayload().candidateProfile()).isEqualTo(new CandidateProfilePayload("南京大学", "计算机专业", List.of()));
    }

    private void stubMessageMapping(
        String userId,
        String assistantId,
        String userContent,
        String assistantContent,
        ChatMessageStatus assistantStatus
    ) {
        when(chatMapper.toMessageResponse(any(ChatMessageEntity.class))).thenAnswer(invocation -> {
            ChatMessageEntity entity = invocation.getArgument(0);
            if (userId.equals(entity.getId())) {
                return response(userId, "user", userContent, entity.getTimestamp());
            }
            String content = assistantStatus == ChatMessageStatus.COMPLETED ? assistantContent : entity.getContent();
            return response(assistantId, "assistant", content, entity.getTimestamp());
        });
    }

    private ChatSessionEntity session(String id, String userId, String title) {
        ChatSessionEntity session = new ChatSessionEntity();
        session.setId(id);
        session.setUserId(userId);
        session.setTitle(title);
        session.setSceneType(ChatScene.GENERAL);
        session.setCreatedAt(1L);
        session.setUpdatedAt(1L);
        return session;
    }

    private ChatMessageEntity message(
        String id,
        String sessionId,
        String userId,
        ChatRole role,
        String content,
        ChatMessageStatus status,
        long timestamp
    ) {
        ChatMessageEntity entity = new ChatMessageEntity();
        entity.setId(id);
        entity.setSessionId(sessionId);
        entity.setUserId(userId);
        entity.setRole(role);
        entity.setContent(content);
        entity.setStatus(status);
        entity.setTimestamp(timestamp);
        return entity;
    }

    private ChatMessageResponse response(String id, String role, String content, long timestamp) {
        return new ChatMessageResponse(id, role, content, timestamp, "completed", null);
    }

    private final class TestChatService extends ChatService {

        private final RecordingEmitter emitter;

        private TestChatService(Executor chatStreamExecutor, RecordingEmitter emitter) {
            super(
                chatSessionRepository,
                chatMessageRepository,
                chatMapper,
                idGenerator,
                clockProvider,
                chatResponder,
                studyPlanService,
                chatStreamExecutor,
                objectMapper
            );
            this.emitter = emitter;
        }

        @Override
        protected SseEmitter createEmitter() {
            return emitter;
        }

        @Override
        protected void sendEvent(SseEmitter emitter, String eventName, Object payload) throws IOException {
            this.emitter.record(eventName, payload);
        }
    }

    private static final class RecordingEmitter extends SseEmitter {

        private final List<RecordedEvent> events = new ArrayList<>();
        private final CountDownLatch completionLatch = new CountDownLatch(1);

        private RecordingEmitter() {
            super(60000L);
        }

        private synchronized void record(String eventName, Object payload) {
            events.add(new RecordedEvent(eventName, payload));
        }

        private synchronized List<RecordedEvent> events() {
            return List.copyOf(events);
        }

        private boolean awaitCompletion(long timeout, TimeUnit unit) throws InterruptedException {
            return completionLatch.await(timeout, unit);
        }

        @Override
        public synchronized void complete() {
            completionLatch.countDown();
        }

        @Override
        public synchronized void completeWithError(Throwable ex) {
            completionLatch.countDown();
        }
    }

    private record RecordedEvent(String eventName, Object payload) {
    }
}
