package com.frontier.kaoyan.backend.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.frontier.kaoyan.backend.chat.api.ChatMessageResponse;
import com.frontier.kaoyan.backend.chat.api.CandidateProfilePayload;
import com.frontier.kaoyan.backend.chat.api.ChatStreamChunkEvent;
import com.frontier.kaoyan.backend.chat.api.ChatStreamCompleteEvent;
import com.frontier.kaoyan.backend.chat.api.ChatStreamErrorEvent;
import com.frontier.kaoyan.backend.chat.api.ChatStreamStartEvent;
import com.frontier.kaoyan.backend.chat.api.ChatStructuredPayloadResponse;
import com.frontier.kaoyan.backend.chat.api.ChatSessionResponse;
import com.frontier.kaoyan.backend.chat.api.MoodAnalysisResponse;
import com.frontier.kaoyan.backend.chat.api.PlanSuggestionPayload;
import com.frontier.kaoyan.backend.chat.api.ProfileHintRequest;
import com.frontier.kaoyan.backend.chat.api.ReviewDimensionPayload;
import com.frontier.kaoyan.backend.chat.api.ReviewSummaryPayload;
import com.frontier.kaoyan.backend.chat.api.SuggestedDayPayload;
import com.frontier.kaoyan.backend.chat.api.SuggestedPhasePayload;
import com.frontier.kaoyan.backend.chat.api.SuggestedWeekPayload;
import com.frontier.kaoyan.backend.chat.model.ChatMessageStatus;
import com.frontier.kaoyan.backend.chat.model.ChatRole;
import com.frontier.kaoyan.backend.common.api.ApiException;
import com.frontier.kaoyan.backend.common.support.ClockProvider;
import com.frontier.kaoyan.backend.common.support.IdGenerator;
import com.frontier.kaoyan.backend.studyplan.StudyPlanService;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class ChatService {

    private static final String DEFAULT_TITLE = "New Chat";
    private static final long STREAM_TIMEOUT_MS = 180000L;
    private static final String MOOD_CONTEXT = "你是一个温柔、克制、不会说教的情绪树洞陪伴者。请先接住情绪，再给少量可执行建议，避免把内容引向学习规划。";
    private static final String SCHOOL_RECOMMENDATION_CONTEXT = "你正在做考研院校推荐。请优先从专业匹配度、考试科目匹配度、每日可投入时长、风险偏好、地区偏好、跨考难度、复习成本以及用户提供的学习备注这些维度综合判断。输出时分成冲刺、稳妥、保底三档，每所学校都要给出适配原因、主要风险和适合的考生画像。关于历年数据（分数线、报录比、复试线等）：只允许引用你确信为真实的数据，必须标注对应年份（如「2024年」）；对不确定的数据，只能给出大致趋势或合理区间估算，并在其后标注（参考值，请以研招网/校方官网为准）；严禁编造任何精确数字，无法确认的指标直接写「暂无公开数据」。";
    private static final String PLAN_PAYLOAD_START = "<PLAN_PAYLOAD_JSON>";
    private static final String PLAN_PAYLOAD_END = "</PLAN_PAYLOAD_JSON>";
    private static final List<String> WEEKDAY_LABELS = List.of("周一", "周二", "周三", "周四", "周五", "周六", "周日");
    private static final Pattern HOURS_PATTERN = Pattern.compile("(\\d+)\\s*小时");
    private static final Pattern PHASE_TITLE_PATTERN = Pattern.compile("^第\\d+阶段.*$");
    private static final Pattern WEEK_TITLE_PATTERN = Pattern.compile("^第\\d+周.*$");
    private static final Pattern DATE_RANGE_PATTERN = Pattern.compile("(20\\d{2}-\\d{2}-\\d{2})\\s*[-~至到]\\s*(20\\d{2}-\\d{2}-\\d{2})");
    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final ChatSessionRepository chatSessionRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatMapper chatMapper;
    private final IdGenerator idGenerator;
    private final ClockProvider clockProvider;
    private final ChatResponder chatResponder;
    private final StudyPlanService studyPlanService;
    private final Executor chatStreamExecutor;
    private final ObjectMapper objectMapper;
    private final ConcurrentMap<String, SessionGuard> sessionGuards = new ConcurrentHashMap<>();

    public ChatService(
        ChatSessionRepository chatSessionRepository,
        ChatMessageRepository chatMessageRepository,
        ChatMapper chatMapper,
        IdGenerator idGenerator,
        ClockProvider clockProvider,
        ChatResponder chatResponder,
        StudyPlanService studyPlanService,
        @Qualifier("chatStreamExecutor") Executor chatStreamExecutor,
        ObjectMapper objectMapper
    ) {
        this.chatSessionRepository = chatSessionRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.chatMapper = chatMapper;
        this.idGenerator = idGenerator;
        this.clockProvider = clockProvider;
        this.chatResponder = chatResponder;
        this.studyPlanService = studyPlanService;
        this.chatStreamExecutor = chatStreamExecutor;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<ChatSessionResponse> getSessions(String userId, String scene) {
        return chatSessionRepository.findByUserIdAndSceneTypeOrderByUpdatedAtDesc(userId, scene)
            .stream()
            .map(chatMapper::toSessionResponse)
            .toList();
    }

    public MoodAnalysisResponse analyzeMood(String message) {
        String rawMessage = message == null ? "" : message;
        log.info("mood_analysis_request message={}", rawMessage);

        String providerMoodType = chatResponder.analyzeMood(rawMessage);
        String moodType = providerMoodType;
        String source = "model";
        if (moodType == null || moodType.isBlank()) {
            moodType = fallbackMoodType(rawMessage);
            source = "fallback";
        }

        log.info(
            "mood_analysis_result source={} providerMoodType={} finalMoodType={} message={}",
            source,
            providerMoodType,
            moodType,
            rawMessage
        );
        return new MoodAnalysisResponse(moodType);
    }

    @Transactional
    public ChatSessionResponse createSession(String userId, String firstQuestion, String scene) {
        long now = clockProvider.now();
        ChatSessionEntity entity = new ChatSessionEntity();
        entity.setId(idGenerator.nextId());
        entity.setUserId(userId);
        entity.setTitle(resolveTitle(firstQuestion));
        entity.setSceneType(scene);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        chatSessionRepository.save(entity);
        return chatMapper.toSessionResponse(entity);
    }

    @Transactional(readOnly = true)
    public List<ChatMessageResponse> getMessages(String userId, String sessionId, String scene) {
        requireSession(userId, sessionId, scene);
        return chatMessageRepository.findBySessionIdAndUserIdOrderByTimestampAsc(sessionId, userId)
            .stream()
            .map(chatMapper::toMessageResponse)
            .toList();
    }

    @Transactional
    public void deleteSession(String userId, String sessionId, String scene) {
        SessionGuard sessionGuard = acquireSessionGuard(sessionId);
        try {
            sessionGuard.deleting = true;
            while (sessionGuard.activeStreams > 0) {
                sessionGuard.idle.awaitUninterruptibly();
            }

            ChatSessionEntity session = requireSession(userId, sessionId, scene);
            chatMessageRepository.deleteBySessionIdAndUserId(sessionId, userId);
            chatSessionRepository.delete(session);
        } finally {
            sessionGuard.deleting = false;
            sessionGuard.idle.signalAll();
            releaseSessionGuard(sessionId, sessionGuard);
        }
    }

    public SseEmitter streamMessage(String userId, String sessionId, String message, String scene, ProfileHintRequest profileHint) {
        String trimmed = message == null ? "" : message.trim();
        if (trimmed.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "message: must not be blank");
        }

        log.info("chat_stream_request sessionId={} scene={} userId={} message={} profileHint={}", sessionId, scene, userId, trimmed, summarizeProfileHint(profileHint));

        SessionGuard sessionGuard = acquireSessionGuard(sessionId);
        SseEmitter emitter = createEmitter();
        try {
            while (sessionGuard.deleting) {
                sessionGuard.idle.awaitUninterruptibly();
            }

            ChatSessionEntity existingSession = requireSession(userId, sessionId, scene);
            StreamSession streamSession = initializeStream(existingSession, userId, sessionId, trimmed);
            List<ChatResponder.ConversationMessage> historyMessages = buildConversationHistory(userId, sessionId, streamSession.assistantMessage().getId());
            ChatIntentAnalysis intentAnalysis = analyzeIntent(scene, historyMessages);
            log.info(
                "chat_intent_result sessionId={} scene={} userId={} latestUserMessage={} intent={}",
                sessionId,
                scene,
                userId,
                trimmed,
                summarizeIntent(intentAnalysis)
            );
            List<ChatResponder.ConversationMessage> conversationMessages = buildConversationMessages(
                userId,
                scene,
                trimmed,
                profileHint,
                historyMessages,
                intentAnalysis
            );
            sessionGuard.activeStreams += 1;
            configureEmitterLifecycle(sessionId, emitter);

            StreamExecution streamExecution = new StreamExecution(
                userId,
                sessionId,
                trimmed,
                scene,
                profileHint,
                streamSession,
                intentAnalysis,
                conversationMessages,
                emitter
            );
            chatStreamExecutor.execute(() -> executeStream(streamExecution));
            return emitter;
        } catch (RuntimeException exception) {
            if (sessionGuard.activeStreams > 0) {
                sessionGuard.activeStreams -= 1;
                sessionGuard.idle.signalAll();
            }
            throw exception;
        } finally {
            releaseSessionGuard(sessionId, sessionGuard);
        }
    }

    protected SseEmitter createEmitter() {
        return new SseEmitter(STREAM_TIMEOUT_MS);
    }

    @Transactional(readOnly = true)
    protected List<ChatResponder.ConversationMessage> buildConversationMessages(
        String userId,
        String scene,
        String userMessage,
        ProfileHintRequest profileHint,
        List<ChatResponder.ConversationMessage> history,
        ChatIntentAnalysis intentAnalysis
    ) {
        List<ChatResponder.ConversationMessage> contextMessages = buildDynamicContextMessages(userId, userMessage, scene, profileHint, intentAnalysis);
        if (contextMessages.isEmpty()) {
            return history;
        }

        java.util.ArrayList<ChatResponder.ConversationMessage> messages = new java.util.ArrayList<>(contextMessages.size() + history.size());
        messages.addAll(contextMessages);
        messages.addAll(history);
        return messages;
    }

    @Transactional(readOnly = true)
    protected List<ChatResponder.ConversationMessage> buildConversationHistory(String userId, String sessionId, String pendingAssistantId) {
        return chatMessageRepository.findBySessionIdAndUserIdOrderByTimestampAsc(sessionId, userId)
            .stream()
            .filter(message -> !pendingAssistantId.equals(message.getId()))
            .filter(message -> message.getRole() == ChatRole.USER || message.getStatus() == ChatMessageStatus.COMPLETED)
            .filter(message -> !message.getContent().isBlank())
            .map(message -> new ChatResponder.ConversationMessage(message.getRole().toApiValue(), message.getContent()))
            .toList();
    }

    @Transactional
    protected StreamSession initializeStream(ChatSessionEntity session, String userId, String sessionId, String message) {
        long now = clockProvider.now();

        if (DEFAULT_TITLE.equals(session.getTitle())) {
            session.setTitle(resolveTitle(message));
        }
        session.setUpdatedAt(now);
        chatSessionRepository.save(session);

        ChatMessageEntity userMessage = new ChatMessageEntity();
        userMessage.setId(idGenerator.nextId());
        userMessage.setSessionId(sessionId);
        userMessage.setUserId(userId);
        userMessage.setRole(ChatRole.USER);
        userMessage.setContent(message);
        userMessage.setStatus(ChatMessageStatus.COMPLETED);
        userMessage.setTimestamp(now);
        chatMessageRepository.save(userMessage);

        ChatMessageEntity assistantMessage = new ChatMessageEntity();
        assistantMessage.setId(idGenerator.nextId());
        assistantMessage.setSessionId(sessionId);
        assistantMessage.setUserId(userId);
        assistantMessage.setRole(ChatRole.ASSISTANT);
        assistantMessage.setContent("");
        assistantMessage.setStatus(ChatMessageStatus.PENDING);
        assistantMessage.setTimestamp(now);
        chatMessageRepository.save(assistantMessage);

        return new StreamSession(session, userMessage, assistantMessage);
    }

    @Transactional
    protected ChatMessageEntity completeAssistantMessage(StreamSession streamSession, String content, ChatStructuredPayloadResponse structuredPayload) {
        long now = clockProvider.now();
        ChatMessageEntity assistantMessage = streamSession.assistantMessage();
        assistantMessage.setContent(content);
        assistantMessage.setStatus(ChatMessageStatus.COMPLETED);
        assistantMessage.setTimestamp(now);
        assistantMessage.setStructuredPayloadJson(chatMapper.toStructuredPayloadJson(structuredPayload));
        chatMessageRepository.save(assistantMessage);

        ChatSessionEntity session = streamSession.session();
        session.setUpdatedAt(now);
        chatSessionRepository.save(session);
        return assistantMessage;
    }

    @Transactional
    protected ChatMessageEntity markAssistantFailed(String userId, String sessionId, Exception exception, String scene, ChatStructuredPayloadResponse structuredPayload) {
        ChatSessionEntity session = requireSession(userId, sessionId, scene);
        List<ChatMessageEntity> messages = chatMessageRepository.findBySessionIdAndUserIdOrderByTimestampAsc(sessionId, userId);
        ChatMessageEntity assistantMessage = messages.stream()
            .filter(message -> message.getRole() == ChatRole.ASSISTANT)
            .reduce((first, second) -> second)
            .orElseGet(() -> createFailedAssistantPlaceholder(userId, sessionId));

        long now = clockProvider.now();
        assistantMessage.setStatus(ChatMessageStatus.FAILED);
        assistantMessage.setTimestamp(now);
        assistantMessage.setContent(assistantMessage.getContent() == null ? "" : assistantMessage.getContent());
        assistantMessage.setStructuredPayloadJson(chatMapper.toStructuredPayloadJson(structuredPayload));
        chatMessageRepository.save(assistantMessage);
        session.setUpdatedAt(now);
        chatSessionRepository.save(session);
        return assistantMessage;
    }

    private ChatMessageEntity createFailedAssistantPlaceholder(String userId, String sessionId) {
        ChatMessageEntity assistantMessage = new ChatMessageEntity();
        assistantMessage.setId(idGenerator.nextId());
        assistantMessage.setSessionId(sessionId);
        assistantMessage.setUserId(userId);
        assistantMessage.setRole(ChatRole.ASSISTANT);
        assistantMessage.setContent("");
        assistantMessage.setStatus(ChatMessageStatus.FAILED);
        assistantMessage.setTimestamp(clockProvider.now());
        return assistantMessage;
    }

    private void executeStream(StreamExecution streamExecution) {
        SessionGuard sessionGuard = acquireSessionGuard(streamExecution.sessionId());
        try {
            ChatStructuredPayloadResponse initialPayload = buildStructuredPayload(
                streamExecution.userId(),
                streamExecution.userMessage(),
                streamExecution.scene(),
                streamExecution.profileHint(),
                streamExecution.intentAnalysis(),
                false,
                null
            );
            log.info("chat_stream_start_payload sessionId={} scene={} userId={} payload={}", streamExecution.sessionId(), streamExecution.scene(), streamExecution.userId(), summarizeStructuredPayload(initialPayload));
            sendEvent(streamExecution.emitter(), "start", new ChatStreamStartEvent(
                streamExecution.sessionId(),
                chatMapper.toMessageResponse(streamExecution.streamSession().userMessage()),
                chatMapper.toMessageResponse(streamExecution.streamSession().assistantMessage()),
                initialPayload
            ));

            StringBuilder visibleContentBuilder = new StringBuilder();
            StringBuilder rawContentBuilder = new StringBuilder();
            ChunkAccumulator chunkAccumulator = new ChunkAccumulator(
                streamExecution.streamSession().assistantMessage().getId(),
                streamExecution.emitter(),
                visibleContentBuilder,
                rawContentBuilder,
                streamExecution.intentAnalysis() != null && streamExecution.intentAnalysis().planSuggestion(),
                streamExecution.intentAnalysis() != null && streamExecution.intentAnalysis().reviewSummary()
            );
            chatResponder.streamReply(
                new ChatResponder.ChatRequest(streamExecution.sessionId(), streamExecution.userId(), streamExecution.conversationMessages()),
                chunkAccumulator::append
            );
            chunkAccumulator.finish();

            ChatStructuredPayloadResponse finalPayload = buildStructuredPayload(
                streamExecution.userId(),
                streamExecution.userMessage(),
                streamExecution.scene(),
                streamExecution.profileHint(),
                streamExecution.intentAnalysis(),
                true,
                rawContentBuilder.toString()
            );
            String renderedContent = renderAssistantContent(finalPayload, rawContentBuilder.toString());
            if (visibleContentBuilder.length() == 0 && !renderedContent.isBlank()) {
                sendEvent(
                    streamExecution.emitter(),
                    "chunk",
                    new ChatStreamChunkEvent(streamExecution.streamSession().assistantMessage().getId(), 0, renderedContent)
                );
            }
            log.info("chat_stream_complete_payload sessionId={} scene={} userId={} payload={}", streamExecution.sessionId(), streamExecution.scene(), streamExecution.userId(), summarizeStructuredPayload(finalPayload));
            ChatMessageEntity completedAssistant = completeAssistantMessage(streamExecution.streamSession(), renderedContent, finalPayload);
            sendEvent(
                streamExecution.emitter(),
                "complete",
                new ChatStreamCompleteEvent(streamExecution.sessionId(), chatMapper.toMessageResponse(completedAssistant), finalPayload)
            );
            safeComplete(streamExecution.emitter());
        } catch (Exception exception) {
            handleStreamFailure(
                streamExecution.userId(),
                streamExecution.sessionId(),
                streamExecution.userMessage(),
                streamExecution.scene(),
                streamExecution.profileHint(),
                streamExecution.intentAnalysis(),
                streamExecution.emitter(),
                exception
            );
        } finally {
            sessionGuard.activeStreams -= 1;
            sessionGuard.idle.signalAll();
            releaseSessionGuard(streamExecution.sessionId(), sessionGuard);
        }
    }

    private void executePlanSuggestionStream(StreamExecution streamExecution) throws IOException {
        StringBuilder contentBuilder = new StringBuilder();
        chatResponder.streamReply(
            new ChatResponder.ChatRequest(streamExecution.sessionId(), streamExecution.userId(), streamExecution.conversationMessages()),
            contentBuilder::append
        );
        String rawContent = contentBuilder.toString();
        String visibleContent = stripPlanPayloadBlock(rawContent);
        ChatStructuredPayloadResponse finalPayload = buildStructuredPayload(
            streamExecution.userId(),
            streamExecution.userMessage(),
            streamExecution.scene(),
            streamExecution.profileHint(),
            streamExecution.intentAnalysis(),
            true,
            rawContent
        );
        String renderedContent = renderAssistantContent(finalPayload, visibleContent);
        log.info("chat_stream_complete_payload sessionId={} scene={} userId={} payload={}", streamExecution.sessionId(), streamExecution.scene(), streamExecution.userId(), summarizeStructuredPayload(finalPayload));
        if (!renderedContent.isBlank()) {
            sendEvent(
                streamExecution.emitter(),
                "chunk",
                new ChatStreamChunkEvent(streamExecution.streamSession().assistantMessage().getId(), 0, renderedContent)
            );
        }

        ChatMessageEntity completedAssistant = completeAssistantMessage(streamExecution.streamSession(), renderedContent, finalPayload);
        sendEvent(
            streamExecution.emitter(),
            "complete",
            new ChatStreamCompleteEvent(streamExecution.sessionId(), chatMapper.toMessageResponse(completedAssistant), finalPayload)
        );
        safeComplete(streamExecution.emitter());
    }

    private void handleStreamFailure(String userId, String sessionId, String userMessage, String scene, ProfileHintRequest profileHint, ChatIntentAnalysis intentAnalysis, SseEmitter emitter, Exception exception) {
        String errorCode = "STREAM_FAILED";
        boolean retryable = true;
        int statusCode = HttpStatus.INTERNAL_SERVER_ERROR.value();
        String message = "Stream request failed";

        if (exception instanceof ChatResponderException chatResponderException) {
            errorCode = chatResponderException.getCode();
            retryable = chatResponderException.isRetryable();
            statusCode = chatResponderException.getStatusCode();
            message = chatResponderException.getMessage();
        }

        log.error("chat_stream_failed userId={} sessionId={} code={} statusCode={}", userId, sessionId, errorCode, statusCode, exception);
        ChatStructuredPayloadResponse payload = buildStructuredPayload(userId, userMessage, scene, profileHint, intentAnalysis, false, null);
        ChatMessageEntity failedAssistant = markAssistantFailedSafely(userId, sessionId, scene, payload);
        if (failedAssistant == null) {
            safeCompleteWithError(emitter, exception);
            return;
        }

        try {
            sendEvent(emitter, "error", new ChatStreamErrorEvent(
                sessionId,
                chatMapper.toMessageResponse(failedAssistant),
                message,
                errorCode,
                retryable,
                statusCode,
                payload
            ));
        } catch (IOException ioException) {
            safeCompleteWithError(emitter, ioException);
            return;
        }
        safeComplete(emitter);
    }

    protected void sendEvent(SseEmitter emitter, String eventName, Object payload) throws IOException {
        emitter.send(SseEmitter.event().name(eventName).data(payload));
    }

    private ChatSessionEntity requireSession(String userId, String sessionId, String scene) {
        return chatSessionRepository.findByIdAndUserIdAndSceneType(sessionId, userId, scene)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Chat session not found"));
    }

    private String resolveTitle(String firstQuestion) {
        if (firstQuestion == null || firstQuestion.isBlank()) {
            return DEFAULT_TITLE;
        }
        String trimmed = firstQuestion.trim();
        return trimmed.length() <= 20 ? trimmed : trimmed.substring(0, 20);
    }

    private void configureEmitterLifecycle(String sessionId, SseEmitter emitter) {
        AtomicBoolean terminal = new AtomicBoolean(false);
        emitter.onCompletion(() -> terminal.set(true));
        emitter.onTimeout(() -> {
            if (terminal.compareAndSet(false, true)) {
                log.debug("chat_stream_timeout sessionId={}", sessionId);
                emitter.complete();
            }
        });
        emitter.onError(error -> {
            if (terminal.compareAndSet(false, true)) {
                log.debug("chat_stream_emitter_error sessionId={}", sessionId, error);
            }
        });
    }

    private ChatMessageEntity markAssistantFailedSafely(String userId, String sessionId, String scene, ChatStructuredPayloadResponse structuredPayload) {
        try {
            return markAssistantFailed(userId, sessionId, null, scene, structuredPayload);
        } catch (ApiException exception) {
            if (exception.getStatus() == HttpStatus.NOT_FOUND) {
                log.debug("skip_mark_assistant_failed_for_missing_session sessionId={} userId={}", sessionId, userId);
                return null;
            }
            throw exception;
        }
    }

    private SessionGuard acquireSessionGuard(String sessionId) {
        SessionGuard sessionGuard = sessionGuards.computeIfAbsent(sessionId, ignored -> new SessionGuard());
        sessionGuard.lock.lock();
        return sessionGuard;
    }

    private void releaseSessionGuard(String sessionId, SessionGuard sessionGuard) {
        sessionGuard.lock.unlock();
        if (!sessionGuard.lock.isLocked() && !sessionGuard.lock.hasQueuedThreads() && sessionGuard.activeStreams == 0 && !sessionGuard.deleting) {
            sessionGuards.remove(sessionId, sessionGuard);
        }
    }

    private void safeComplete(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (RuntimeException exception) {
            log.debug("chat_stream_complete_ignored", exception);
        }
    }

    private void safeCompleteWithError(SseEmitter emitter, Exception exception) {
        try {
            emitter.completeWithError(exception);
        } catch (RuntimeException runtimeException) {
            log.debug("chat_stream_complete_with_error_ignored", runtimeException);
        }
    }

    private final class ChunkAccumulator {

        private final String assistantMessageId;
        private final SseEmitter emitter;
        private final StringBuilder visibleContentBuilder;
        private final StringBuilder rawContentBuilder;
        private final boolean extractPlanPayload;
        private final boolean suppressVisibleOutput;
        private final StringBuilder pendingBuffer;
        private boolean insidePlanPayload;
        private int index;

        private ChunkAccumulator(
            String assistantMessageId,
            SseEmitter emitter,
            StringBuilder visibleContentBuilder,
            StringBuilder rawContentBuilder,
            boolean extractPlanPayload,
            boolean suppressVisibleOutput
        ) {
            this.assistantMessageId = assistantMessageId;
            this.emitter = emitter;
            this.visibleContentBuilder = visibleContentBuilder;
            this.rawContentBuilder = rawContentBuilder;
            this.extractPlanPayload = extractPlanPayload;
            this.suppressVisibleOutput = suppressVisibleOutput;
            this.pendingBuffer = new StringBuilder();
            this.insidePlanPayload = false;
            this.index = 0;
        }

        private void append(String chunk) {
            try {
                rawContentBuilder.append(chunk);
                if (!extractPlanPayload) {
                    if (suppressVisibleOutput) {
                        return;
                    }
                    emitVisibleChunk(chunk, visibleContentBuilder, emitter, assistantMessageId, index);
                    if (!chunk.isEmpty()) {
                        index += 1;
                    }
                    return;
                }
                pendingBuffer.append(chunk);
                flushPending(false);
            } catch (IOException exception) {
                throw new ChatResponderException(
                    "Stream response failed",
                    "SSE_WRITE_FAILED",
                    true,
                    HttpStatus.BAD_GATEWAY.value(),
                    exception
                );
            }
        }

        private void finish() {
            try {
                flushPending(true);
            } catch (IOException exception) {
                throw new ChatResponderException(
                    "Stream response failed",
                    "SSE_WRITE_FAILED",
                    true,
                    HttpStatus.BAD_GATEWAY.value(),
                    exception
                );
            }
        }

        private void flushPending(boolean finalFlush) throws IOException {
            while (pendingBuffer.length() > 0) {
                if (insidePlanPayload) {
                    int endIndex = pendingBuffer.indexOf(PLAN_PAYLOAD_END);
                    if (endIndex >= 0) {
                        pendingBuffer.delete(0, endIndex + PLAN_PAYLOAD_END.length());
                        insidePlanPayload = false;
                        continue;
                    }
                    if (finalFlush) {
                        pendingBuffer.setLength(0);
                    } else {
                        int keepLength = Math.min(pendingBuffer.length(), PLAN_PAYLOAD_END.length() - 1);
                        pendingBuffer.delete(0, pendingBuffer.length() - keepLength);
                    }
                    return;
                }

                int startIndex = pendingBuffer.indexOf(PLAN_PAYLOAD_START);
                if (startIndex >= 0) {
                    String visiblePart = pendingBuffer.substring(0, startIndex);
                    emitVisible(visiblePart);
                    pendingBuffer.delete(0, startIndex + PLAN_PAYLOAD_START.length());
                    insidePlanPayload = true;
                    continue;
                }

                if (finalFlush) {
                    emitVisible(pendingBuffer.toString());
                    pendingBuffer.setLength(0);
                    return;
                }

                int keepLength = Math.min(pendingBuffer.length(), PLAN_PAYLOAD_START.length() - 1);
                int flushLength = pendingBuffer.length() - keepLength;
                if (flushLength <= 0) {
                    return;
                }
                String visiblePart = pendingBuffer.substring(0, flushLength);
                emitVisible(visiblePart);
                pendingBuffer.delete(0, flushLength);
            }
        }

        private void emitVisible(String visiblePart) throws IOException {
            if (visiblePart == null || visiblePart.isEmpty()) {
                return;
            }
            emitVisibleChunk(visiblePart, visibleContentBuilder, emitter, assistantMessageId, index);
            index += 1;
        }
    }

    public record StreamSession(
        ChatSessionEntity session,
        ChatMessageEntity userMessage,
        ChatMessageEntity assistantMessage
    ) {
    }

    private record StreamExecution(
        String userId,
        String sessionId,
        String userMessage,
        String scene,
        ProfileHintRequest profileHint,
        StreamSession streamSession,
        ChatIntentAnalysis intentAnalysis,
        List<ChatResponder.ConversationMessage> conversationMessages,
        SseEmitter emitter
    ) {
    }

    private static final class SessionGuard {

        private final ReentrantLock lock = new ReentrantLock();
        private final Condition idle = lock.newCondition();
        private int activeStreams;
        private boolean deleting;
    }

    private ChatStructuredPayloadResponse buildStructuredPayload(
        String userId,
        String userMessage,
        String scene,
        ProfileHintRequest profileHint,
        ChatIntentAnalysis intentAnalysis,
        boolean allowReviewSummary,
        String assistantReply
    ) {
        if (ChatScene.MOOD.equals(scene)) {
            return null;
        }

        ChatIntentAnalysis safeIntent = intentAnalysis == null ? fallbackIntentAnalysis(userMessage) : intentAnalysis;
        boolean exposeReviewSummary = allowReviewSummary && safeIntent.reviewSummary();
        String proposalInput = augmentMessageWithProfileHint(userMessage, profileHint);

        CandidateProfilePayload candidateProfile = studyPlanService.buildCandidateProfile(userId, proposalInput)
            .map(profile -> new CandidateProfilePayload(profile.targetSchool(), profile.targetMajor(), profile.examSubjects()))
            .orElse(null);
        boolean exposeCandidateProfile = safeIntent.candidateProfile();

        StudyPlanService.PlanProposal proposal = null;
        if (safeIntent.planSuggestion()) {
            proposal = studyPlanService.buildPlanProposal(userId, proposalInput).orElse(null);
        }
        boolean exposePlanSuggestion = safeIntent.planSuggestion();

        if (!exposeCandidateProfile) {
            candidateProfile = null;
        }

        PlanSuggestionPayload planSuggestion = exposePlanSuggestion && proposal != null && assistantReply != null && !assistantReply.isBlank()
            ? toPlanSuggestionPayload(userId, userMessage, proposal, assistantReply)
            : null;

        ReviewSummaryPayload reviewSummary = exposeReviewSummary
            ? buildReviewSummary(userId)
            : null;

        if (candidateProfile == null && planSuggestion == null && reviewSummary == null) {
            log.info(
                "chat_payload_decision userId={} scene={} safeIntent={} profileHint={} proposalInput={} candidateProfileBuilt={} planProposalBuilt={} exposeCandidateProfile={} exposePlanSuggestion={} allowReviewSummary={} finalPayload=null",
                userId,
                scene,
                summarizeIntent(safeIntent),
                summarizeProfileHint(profileHint),
                proposalInput,
                candidateProfile != null,
                proposal != null,
                exposeCandidateProfile,
                exposePlanSuggestion,
                allowReviewSummary
            );
            return null;
        }

        ChatStructuredPayloadResponse payload = new ChatStructuredPayloadResponse(candidateProfile, planSuggestion, reviewSummary);
        log.info(
            "chat_payload_decision userId={} scene={} safeIntent={} profileHint={} proposalInput={} candidateProfileBuilt={} planProposalBuilt={} exposeCandidateProfile={} exposePlanSuggestion={} allowReviewSummary={} finalPayload={}",
            userId,
            scene,
            summarizeIntent(safeIntent),
            summarizeProfileHint(profileHint),
            proposalInput,
            candidateProfile != null,
            proposal != null,
            exposeCandidateProfile,
            exposePlanSuggestion,
            allowReviewSummary,
            summarizeStructuredPayload(payload)
        );
        return payload;
    }

    private List<ChatResponder.ConversationMessage> buildDynamicContextMessages(
        String userId,
        String userMessage,
        String scene,
        ProfileHintRequest profileHint,
        ChatIntentAnalysis intentAnalysis
    ) {
        if (ChatScene.MOOD.equals(scene)) {
            return List.of(new ChatResponder.ConversationMessage("system", MOOD_CONTEXT));
        }

        ChatIntentAnalysis safeIntent = intentAnalysis == null ? fallbackIntentAnalysis(userMessage) : intentAnalysis;

        if (safeIntent.reviewSummary()) {
            ReviewSummaryPayload summary = buildReviewSummary(userId);
            if (summary != null) {
                return List.of(new ChatResponder.ConversationMessage("system", buildReviewContext(userId, summary)));
            }
        }

        if (looksLikeSchoolRecommendationRequest(userMessage)) {
            return List.of(new ChatResponder.ConversationMessage("system", buildSchoolRecommendationContext(userId, userMessage, profileHint)));
        }

        if (safeIntent.planSuggestion()) {
            StudyPlanService.PlanProposal proposal = studyPlanService.buildPlanProposal(userId, augmentMessageWithProfileHint(userMessage, profileHint)).orElse(null);
            if (proposal != null) {
                return List.of(new ChatResponder.ConversationMessage("system", buildSuggestionContext(userId, userMessage, proposal)));
            }
        }

        return List.of();
    }

    private String augmentMessageWithProfileHint(String userMessage, ProfileHintRequest profileHint) {
        if (profileHint == null) {
            return userMessage;
        }
        String school = profileHint.targetSchool() == null ? "" : profileHint.targetSchool().trim();
        String major = profileHint.targetMajor() == null ? "" : profileHint.targetMajor().trim();
        if (school.isBlank() && major.isBlank()) {
            return userMessage;
        }

        StringBuilder builder = new StringBuilder();
        if (!school.isBlank()) {
            builder.append("目标院校: ").append(school).append('\n');
        }
        if (!major.isBlank()) {
            builder.append("目标专业: ").append(major).append('\n');
        }
        if (userMessage != null) {
            builder.append(userMessage);
        }
        return builder.toString();
    }

    private boolean looksLikeCandidateProfileRequest(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return false;
        }

        String normalized = userMessage.trim();
        return normalized.contains("目标院校")
            || normalized.contains("目标专业")
            || normalized.matches(".*(?:报考|考|申请).*(?:大学|学院|学校|研究所).*")
            || normalized.matches(".*(?:大学|学院|学校|研究所).*(?:专业).*")
            || normalized.toLowerCase().matches(".*(?:apply|applying|target|school|major|university|college).*" );
    }

    private boolean looksLikePlanSuggestionRequest(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return false;
        }

        String normalized = userMessage.trim();
        String lower = normalized.toLowerCase();
        return normalized.contains("计划")
            || normalized.contains("规划")
            || normalized.contains("安排")
            || normalized.contains("备考方案")
            || normalized.contains("学习方案")
            || normalized.contains("怎么学")
            || normalized.contains("如何准备")
            || lower.contains("plan")
            || lower.contains("schedule")
            || lower.contains("roadmap");
    }

    private boolean looksLikeSchoolRecommendationRequest(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return false;
        }

        String normalized = userMessage.trim();
        String lower = normalized.toLowerCase(Locale.ROOT);
        return normalized.contains("择校")
            || normalized.contains("院校推荐")
            || normalized.contains("推荐学校")
            || normalized.contains("推荐院校")
            || normalized.contains("冲稳保")
            || normalized.contains("报什么学校")
            || normalized.contains("考什么学校")
            || normalized.contains("适合什么学校")
            || lower.contains("school recommendation")
            || lower.contains("recommend school")
            || lower.contains("target school");
    }

    private PlanSuggestionPayload toPlanSuggestionPayload(String userId, String userMessage, StudyPlanService.PlanProposal proposal, String assistantReply) {
        if (assistantReply != null && !assistantReply.isBlank()) {
            com.frontier.kaoyan.backend.studyplan.api.StudyPlanResponse studyPlan = studyPlanService.getStudyPlan(userId);
            List<String> allowedSubjects = studyPlan.profile() == null || studyPlan.profile().examSubjects() == null || studyPlan.profile().examSubjects().isEmpty()
                ? proposal.examSubjects()
                : studyPlan.profile().examSubjects();
            PlanSuggestionPayload parsed = parsePlanSuggestionFromReply(proposal, normalizeSuggestionSubjects(allowedSubjects, proposal.examSubjects()), assistantReply);
            if (parsed != null) {
                PlanSuggestionPayload constrained = validateAndConstrainGeneratedPlanSuggestion(parsed, proposal, allowedSubjects);
                if (constrained != null) {
                    log.info("chat_plan_suggestion_source source=fixed_section_text");
                    return constrained;
                }
            }
        }

        com.frontier.kaoyan.backend.studyplan.api.StudyPlanResponse studyPlan = studyPlanService.getStudyPlan(userId);
        List<String> allowedSubjects = studyPlan.profile() == null || studyPlan.profile().examSubjects() == null || studyPlan.profile().examSubjects().isEmpty()
            ? proposal.examSubjects()
            : studyPlan.profile().examSubjects();
        log.warn(
            "chat_plan_suggestion_fallback reason=single_call_payload_missing targetSchool={} targetMajor={} allowedSubjects={} payloadStartPresent={} payloadEndPresent={} assistantReplyPreview={}",
            proposal.targetSchool(),
            proposal.targetMajor(),
            allowedSubjects,
            assistantReply != null && assistantReply.contains(PLAN_PAYLOAD_START),
            assistantReply != null && assistantReply.contains(PLAN_PAYLOAD_END),
            summarizeAssistantReply(assistantReply)
        );
        allowedSubjects = normalizeSuggestionSubjects(allowedSubjects, proposal.examSubjects());
        return buildDefaultPlanSuggestion(proposal, allowedSubjects);
    }

    private String renderAssistantContent(ChatStructuredPayloadResponse payload, String rawContent) {
        if (payload != null && payload.reviewSummary() != null) {
            return buildReviewSummaryText(payload.reviewSummary());
        }
        if (payload != null && payload.planSuggestion() != null) {
            return buildPlanSuggestionSummary(payload.planSuggestion());
        }
        return rawContent == null ? "" : rawContent;
    }

    private String buildReviewSummaryText(ReviewSummaryPayload summary) {
        if (summary == null || summary.dimensions() == null || summary.dimensions().isEmpty()) {
            return "已根据你今天的真实学习数据生成复盘，详细分析见下方复盘卡片。";
        }
        String scoreSummary = summary.dimensions().stream()
            .filter(java.util.Objects::nonNull)
            .map(item -> String.format(Locale.ROOT, "%s%d分", nullableLabel(item.title(), "指标"), item.score()))
            .reduce((left, right) -> left + "、" + right)
            .orElse("已生成复盘");
        return scoreSummary + "，详细分析见下方复盘卡片。";
    }

    private String buildPlanSuggestionSummary(PlanSuggestionPayload suggestion) {
        if (suggestion == null) {
            return "";
        }
        int phaseCount = suggestion.suggestedPhases() == null ? 0 : suggestion.suggestedPhases().size();
        int weekCount = suggestion.futureWeeks() == null ? 0 : suggestion.futureWeeks().size();
        return String.format(
            Locale.ROOT,
            "已根据你确认的信息生成一版学习规划，包含 %d 个阶段和 %d 周周内安排，详细内容已同步到下方规划卡片；确认后可直接写入学习规划页。",
            phaseCount,
            weekCount
        );
    }

    private String renderPlanSuggestionText(PlanSuggestionPayload suggestion) {
        if (suggestion == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        builder.append("全局计划\n\n");
        for (String item : safeList(suggestion.globalPlan())) {
            builder.append("[ ] ").append(item).append("\n\n");
        }
        builder.append("建议阶段\n\n");
        for (SuggestedPhasePayload phase : safePhaseList(suggestion.suggestedPhases())) {
            builder.append(phase.title()).append("\n\n");
            builder.append(phase.startDate()).append(" - ").append(phase.endDate()).append("\n");
            builder.append(phase.goal()).append("\n\n");
            for (String item : safeList(phase.checklist())) {
                builder.append("[ ] ").append(item).append("\n\n");
            }
        }
        builder.append("未来几周\n\n");
        for (SuggestedWeekPayload week : safeWeekList(suggestion.futureWeeks())) {
            builder.append(week.title()).append("\n\n");
            builder.append(week.goal()).append("\n\n");
            builder.append(week.focus()).append("\n\n");
            for (String item : safeList(week.tasks())) {
                builder.append("[ ] ").append(item).append("\n\n");
            }
            if (week.dailyPlan() != null && !week.dailyPlan().isEmpty()) {
                builder.append("递进日计划\n\n");
                for (SuggestedDayPayload day : week.dailyPlan()) {
                    if (day == null) {
                        continue;
                    }
                    builder.append(day.dayLabel()).append("\n\n");
                    builder.append(day.focus()).append("\n");
                    for (String item : safeList(day.tasks())) {
                        builder.append("[ ] ").append(item).append("\n\n");
                    }
                }
            }
        }
        return builder.toString().trim();
    }

    private List<String> safeList(List<String> values) {
        return values == null ? List.of() : values.stream().filter(this::isNonBlank).toList();
    }

    private List<SuggestedPhasePayload> safePhaseList(List<SuggestedPhasePayload> values) {
        return values == null ? List.of() : values.stream().filter(java.util.Objects::nonNull).toList();
    }

    private List<SuggestedWeekPayload> safeWeekList(List<SuggestedWeekPayload> values) {
        return values == null ? List.of() : values.stream().filter(java.util.Objects::nonNull).toList();
    }

    private String summarizeAssistantReply(String assistantReply) {
        if (!isNonBlank(assistantReply)) {
            return "blank";
        }
        String normalized = assistantReply.replaceAll("\\s+", " ").trim();
        return normalized.length() <= 240 ? normalized : normalized.substring(0, 240) + "...";
    }

    private String summarizePayloadJson(String payloadJson) {
        if (!isNonBlank(payloadJson)) {
            return "blank";
        }
        String normalized = payloadJson.replaceAll("\\s+", " ").trim();
        return normalized.length() <= 240 ? normalized : normalized.substring(0, 240) + "...";
    }

    private boolean isPlanPayloadRequested(ChatIntentAnalysis intentAnalysis) {
        return intentAnalysis != null && intentAnalysis.planSuggestion();
    }

    private String appendVisibleChunk(String value, StringBuilder visibleContentBuilder) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        visibleContentBuilder.append(value);
        return value;
    }

    private void emitVisibleChunk(String value, StringBuilder visibleContentBuilder, SseEmitter emitter, String assistantMessageId, int index) throws IOException {
        String visible = appendVisibleChunk(value, visibleContentBuilder);
        if (!visible.isEmpty()) {
            sendEvent(emitter, "chunk", new ChatStreamChunkEvent(assistantMessageId, index, visible));
        }
    }

    private PlanSuggestionPayload buildDefaultPlanSuggestion(StudyPlanService.PlanProposal proposal, List<String> allowedSubjects) {
        List<SuggestedPhasePayload> phases = buildSuggestedPhases(proposal);
        int displayedWeekCount = 4;
        return new PlanSuggestionPayload(
            proposal.targetSchool(),
            proposal.targetMajor(),
            proposal.currentProgress(),
            proposal.dailyHours(),
            proposal.examDate(),
            allowedSubjects,
            List.of(
                String.format("围绕%s建立长期主线，先固定每天%d小时的稳定时段。", proposal.targetMajor(), proposal.dailyHours()),
                String.format("按%s并行推进，但任务内容只围绕这些考试科目展开，不额外引入其他科目。", String.join("、", allowedSubjects)),
                String.format("每周预留复盘与回补时间，并记得用\"%s\"提醒自己把节奏稳住。", proposal.currentProgress())
            ),
            phases,
            java.util.stream.IntStream.range(0, displayedWeekCount)
                .mapToObj(index -> new SuggestedWeekPayload(
                    "第" + (index + 1) + "周",
                    defaultWeekGoal(index),
                    String.format("本周围绕%s展开，保持%s小时/天的节奏，并在周末做一次短复盘。", summarizeWeekFocus(allowedSubjects, allowedSubjects), proposal.dailyHours()),
                    buildWeekActions(allowedSubjects, null, index + 1, null),
                    buildDailyPlans(allowedSubjects, proposal.dailyHours(), null, index + 1, defaultWeekGoal(index), proposal.currentProgress())
                ))
                .toList()
        );
    }

    private PlanSuggestionPayload validateAndConstrainGeneratedPlanSuggestion(
        PlanSuggestionPayload suggestion,
        StudyPlanService.PlanProposal proposal,
        List<String> allowedSubjects
    ) {
        PlanSuggestionPayload constrained = constrainPlanSuggestionToSubjects(suggestion, allowedSubjects);
        if (constrained == null) {
            log.warn("chat_plan_suggestion_rejected reason=subject_constraint allowedSubjects={} generatedSubjects={}", allowedSubjects, suggestion == null ? null : suggestion.examSubjects());
            return null;
        }

        PlanSuggestionPayload repaired = repairGeneratedPlanSuggestion(constrained, proposal, allowedSubjects);
        if (!hasMinimallyUsableGeneratedPlanStructure(repaired, proposal, allowedSubjects)) {
            log.warn("chat_plan_suggestion_rejected reason=structure_validation payload={}", summarizePlanSuggestion(repaired));
            return null;
        }
        return repaired;
    }

    private PlanSuggestionPayload repairGeneratedPlanSuggestion(
        PlanSuggestionPayload suggestion,
        StudyPlanService.PlanProposal proposal,
        List<String> allowedSubjects
    ) {
        PlanSuggestionPayload fallback = buildDefaultPlanSuggestion(proposal, normalizeSuggestionSubjects(allowedSubjects, proposal.examSubjects()));
        List<String> normalizedSubjects = normalizeSuggestionSubjects(allowedSubjects, proposal.examSubjects());
        List<String> globalPlan = normalizeGlobalPlan(suggestion == null ? null : suggestion.globalPlan(), fallback.globalPlan());
        List<SuggestedPhasePayload> phases = normalizeSuggestedPhases(suggestion == null ? null : suggestion.suggestedPhases(), fallback.suggestedPhases(), proposal.examDate());
        List<SuggestedWeekPayload> weeks = normalizeSuggestedWeeks(suggestion == null ? null : suggestion.futureWeeks(), fallback.futureWeeks(), proposal, normalizedSubjects);
        return new PlanSuggestionPayload(
            firstNonBlank(suggestion == null ? null : suggestion.targetSchool(), proposal.targetSchool()),
            firstNonBlank(suggestion == null ? null : suggestion.targetMajor(), proposal.targetMajor()),
            firstNonBlank(suggestion == null ? null : suggestion.currentProgress(), proposal.currentProgress()),
            proposal.dailyHours(),
            proposal.examDate(),
            normalizedSubjects,
            globalPlan,
            phases,
            weeks
        );
    }

    private PlanSuggestionPayload constrainPlanSuggestionToSubjects(PlanSuggestionPayload suggestion, List<String> allowedSubjects) {
        List<String> normalizedAllowedSubjects = normalizeSuggestionSubjects(allowedSubjects, allowedSubjects);
        if (normalizedAllowedSubjects.isEmpty() || suggestion == null) {
            return suggestion;
        }

        List<String> returnedSubjects = normalizeSuggestionSubjects(suggestion.examSubjects(), normalizedAllowedSubjects);
        if (!returnedSubjects.equals(normalizedAllowedSubjects)) {
            log.info("chat_plan_suggestion_subjects_normalized allowedSubjects={} generatedSubjects={}", normalizedAllowedSubjects, suggestion.examSubjects());
        }

        return new PlanSuggestionPayload(
            suggestion.targetSchool(),
            suggestion.targetMajor(),
            suggestion.currentProgress(),
            suggestion.dailyHours(),
            suggestion.examDate(),
            normalizedAllowedSubjects,
            suggestion.globalPlan(),
            suggestion.suggestedPhases(),
            suggestion.futureWeeks()
        );
    }

    private String buildPlanSuggestionGenerationContext(
        com.frontier.kaoyan.backend.studyplan.api.StudyPlanResponse studyPlan,
        StudyPlanService.PlanProposal proposal,
        List<String> allowedSubjects
    ) {
        com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile = studyPlan.profile();
        int expectedPhaseCount = deriveStageCount(proposal);
        int expectedWeekCount = 4;
        StringBuilder builder = new StringBuilder();
        builder.append("已确认参数:\n");
        builder.append("- 目标院校: ").append(resolveTargetSchool(profile, proposal)).append('\n');
        builder.append("- 目标专业: ").append(resolveTargetMajor(profile, proposal)).append('\n');
        builder.append("- 座右铭/备注: ").append(resolveCurrentProgress(profile, proposal)).append('\n');
        builder.append("- 每日时长: ").append(resolveDailyHours(profile, proposal)).append("小时\n");
        builder.append("- 考试日期: ").append(resolveExamDate(profile, proposal)).append('\n');
        builder.append("- 考试科目: ").append(String.join("、", normalizeSuggestionSubjects(allowedSubjects, proposal.examSubjects()))).append('\n');
        builder.append("- 本轮用户补充要求: ").append(userMessageSummary(proposal)).append('\n');
        builder.append("约束:\n");
        builder.append("- 建议阶段数: ").append(expectedPhaseCount).append(" 个。\n");
        builder.append("- 未来几周固定输出前 ").append(expectedWeekCount).append(" 周。\n");
        return builder.toString();
    }

    private String userMessageSummary(StudyPlanService.PlanProposal proposal) {
        java.util.ArrayList<String> parts = new java.util.ArrayList<>();
        if (proposal.explicitTargetSchool()) {
            parts.add("目标院校已由用户本轮明确确认");
        }
        if (proposal.explicitTargetMajor()) {
            parts.add("目标专业已由用户本轮明确确认");
        }
        if (proposal.explicitExamSubjects()) {
            parts.add("考试科目以本轮输入为准");
        }
        if (proposal.explicitDailyHours()) {
            parts.add("每日时长以本轮输入为准");
        }
        if (proposal.explicitExamDate()) {
            parts.add("考试日期以本轮输入为准");
        }
        if (proposal.explicitCurrentProgress()) {
            parts.add("座右铭或备注以本轮输入为准");
        }
        return parts.isEmpty() ? "无额外明确补充，按已确认参数生成" : String.join("；", parts);
    }

    private boolean hasMinimallyUsableGeneratedPlanStructure(
        PlanSuggestionPayload suggestion,
        StudyPlanService.PlanProposal proposal,
        List<String> allowedSubjects
    ) {
        if (suggestion == null
            || suggestion.globalPlan() == null || suggestion.globalPlan().isEmpty()
            || suggestion.suggestedPhases() == null || suggestion.suggestedPhases().isEmpty()
            || suggestion.futureWeeks() == null || suggestion.futureWeeks().isEmpty()) {
            return false;
        }

        if (suggestion.dailyHours() != proposal.dailyHours()) {
            return false;
        }
        if (!suggestion.examDate().equals(proposal.examDate())) {
            return false;
        }
        if (!isNonBlank(suggestion.targetSchool()) || !isNonBlank(suggestion.targetMajor()) || !isNonBlank(suggestion.currentProgress())) {
            return false;
        }
        if (suggestion.globalPlan().stream().anyMatch(item -> !isNonBlank(item))) {
            return false;
        }

        LocalDate examDate;
        try {
            examDate = LocalDate.parse(suggestion.examDate());
        } catch (Exception exception) {
            return false;
        }

        LocalDate lastEndDate = null;
        for (SuggestedPhasePayload phase : suggestion.suggestedPhases()) {
            if (phase == null || !isNonBlank(phase.title()) || !isNonBlank(phase.goal()) || phase.checklist() == null || phase.checklist().isEmpty()) {
                return false;
            }
            if (phase.checklist().stream().anyMatch(item -> !isNonBlank(item))) {
                return false;
            }
            try {
                LocalDate startDate = LocalDate.parse(phase.startDate());
                LocalDate endDate = LocalDate.parse(phase.endDate());
                if (endDate.isBefore(startDate) || endDate.isAfter(examDate)) {
                    return false;
                }
                if (lastEndDate != null && startDate.isBefore(lastEndDate)) {
                    return false;
                }
                lastEndDate = endDate;
            } catch (Exception exception) {
                return false;
            }
        }

        for (SuggestedWeekPayload week : suggestion.futureWeeks()) {
            if (week == null || !isNonBlank(week.title()) || !isNonBlank(week.goal()) || !isNonBlank(week.focus()) || week.tasks() == null || week.tasks().isEmpty()) {
                return false;
            }
            if (week.tasks().stream().anyMatch(item -> !isNonBlank(item))) {
                return false;
            }
            if (week.dailyPlan() != null) {
                if (week.dailyPlan().isEmpty()) {
                    return false;
                }
                for (SuggestedDayPayload day : week.dailyPlan()) {
                    if (day == null || !isNonBlank(day.dayLabel()) || !isNonBlank(day.focus()) || day.tasks() == null || day.tasks().isEmpty()) {
                        return false;
                    }
                    if (day.tasks().stream().anyMatch(item -> !isNonBlank(item))) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    private List<String> normalizeGlobalPlan(List<String> generated, List<String> fallback) {
        java.util.ArrayList<String> normalized = new java.util.ArrayList<>();
        if (generated != null) {
            generated.stream().filter(this::isNonBlank).map(String::trim).forEach(normalized::add);
        }
        if (normalized.isEmpty()) {
            normalized.addAll(fallback);
        }
        for (String item : fallback) {
            if (normalized.size() >= 3) {
                break;
            }
            if (!normalized.contains(item)) {
                normalized.add(item);
            }
        }
        return normalized.stream().limit(3).toList();
    }

    private List<SuggestedPhasePayload> normalizeSuggestedPhases(
        List<SuggestedPhasePayload> generated,
        List<SuggestedPhasePayload> fallback,
        String examDateText
    ) {
        java.util.ArrayList<SuggestedPhasePayload> normalized = new java.util.ArrayList<>();
        int targetSize = fallback.size();
        for (int index = 0; index < targetSize; index += 1) {
            SuggestedPhasePayload base = fallback.get(index);
            SuggestedPhasePayload candidate = generated != null && index < generated.size() ? generated.get(index) : null;
            normalized.add(normalizePhase(candidate, base, examDateText));
        }
        return normalized;
    }

    private SuggestedPhasePayload normalizePhase(SuggestedPhasePayload candidate, SuggestedPhasePayload fallback, String examDateText) {
        return new SuggestedPhasePayload(
            firstNonBlank(candidate == null ? null : candidate.title(), fallback.title()),
            fallback.startDate(),
            fallback.endDate(),
            firstNonBlank(candidate == null ? null : candidate.goal(), fallback.goal()),
            normalizeStringList(candidate == null ? null : candidate.checklist(), fallback.checklist(), 3)
        );
    }

    private List<SuggestedWeekPayload> normalizeSuggestedWeeks(
        List<SuggestedWeekPayload> generated,
        List<SuggestedWeekPayload> fallback,
        StudyPlanService.PlanProposal proposal,
        List<String> allowedSubjects
    ) {
        java.util.ArrayList<SuggestedWeekPayload> normalized = new java.util.ArrayList<>();
        int targetSize = Math.max(generated == null ? 0 : generated.size(), fallback.size());
        for (int index = 0; index < targetSize; index += 1) {
            SuggestedWeekPayload base = index < fallback.size() ? fallback.get(index) : buildFallbackWeek(proposal, allowedSubjects, index + 1);
            SuggestedWeekPayload candidate = generated != null && index < generated.size() ? generated.get(index) : null;
            normalized.add(normalizeWeek(candidate, base, proposal, allowedSubjects, index + 1));
        }
        return normalized;
    }

    private SuggestedWeekPayload buildFallbackWeek(StudyPlanService.PlanProposal proposal, List<String> allowedSubjects, int weekNumber) {
        String goal = defaultWeekGoal(weekNumber - 1);
        return new SuggestedWeekPayload(
            "第" + weekNumber + "周",
            goal,
            String.format("本周围绕%s展开，保持%s小时/天的节奏，并在周末做一次短复盘。", summarizeWeekFocus(allowedSubjects, allowedSubjects), proposal.dailyHours()),
            buildWeekActions(allowedSubjects, null, weekNumber, null),
            buildDailyPlans(allowedSubjects, proposal.dailyHours(), null, weekNumber, goal, proposal.currentProgress())
        );
    }

    private SuggestedWeekPayload normalizeWeek(
        SuggestedWeekPayload candidate,
        SuggestedWeekPayload fallback,
        StudyPlanService.PlanProposal proposal,
        List<String> allowedSubjects,
        int weekNumber
    ) {
        List<String> prioritizedSubjects = prioritizePlanSubjects(allowedSubjects, proposal.currentProgress());
        String title = firstNonBlank(candidate == null ? null : candidate.title(), fallback.title(), "第" + weekNumber + "周");
        String goal = firstNonBlank(candidate == null ? null : candidate.goal(), candidate == null ? null : candidate.focus(), fallback.goal(), defaultWeekGoal(weekNumber - 1));
        boolean hasCandidateTasks = candidate != null && candidate.tasks() != null && !candidate.tasks().isEmpty();
        List<String> tasks = hasCandidateTasks
            ? completeWeekTasks(candidate.tasks(), goal, firstNonBlank(candidate.focus(), goal), prioritizedSubjects)
            : completeWeekTasks(fallback.tasks(), goal, fallback.focus(), prioritizedSubjects);
        String focus = firstNonBlank(candidate == null ? null : candidate.focus(), deriveWeekFocusFromTasks(tasks, goal), fallback.focus(), goal);
        List<SuggestedDayPayload> dailyPlan = normalizeDailyPlan(
            candidate == null ? null : candidate.dailyPlan(),
            fallback.dailyPlan(),
            tasks,
            goal,
            focus,
            prioritizedSubjects,
            proposal.dailyHours(),
            weekNumber
        );
        return new SuggestedWeekPayload(title, goal, focus, tasks, dailyPlan);
    }

    private List<SuggestedDayPayload> normalizeDailyPlan(
        List<SuggestedDayPayload> generated,
        List<SuggestedDayPayload> fallback,
        List<String> weekTasks,
        String weekGoal,
        String weekFocus,
        List<String> allowedSubjects,
        int dailyHours,
        int weekNumber
    ) {
        java.util.LinkedHashMap<String, SuggestedDayPayload> generatedByDay = new java.util.LinkedHashMap<>();
        if (generated != null) {
            for (SuggestedDayPayload day : generated) {
                if (day == null) {
                    continue;
                }
                String label = normalizeDayLabel(day.dayLabel());
                if (label != null && !generatedByDay.containsKey(label)) {
                    generatedByDay.put(label, day);
                }
            }
        }
        if (!generatedByDay.isEmpty()) {
            java.util.ArrayList<SuggestedDayPayload> normalized = new java.util.ArrayList<>();
            for (String label : WEEKDAY_LABELS) {
                SuggestedDayPayload candidate = generatedByDay.get(label);
                if (candidate == null) {
                    continue;
                }
                normalized.add(normalizeDay(candidate, null, weekTasks, weekGoal, weekFocus, allowedSubjects, dailyHours, weekNumber, normalized.size()));
            }
            return normalized;
        }
        java.util.ArrayList<SuggestedDayPayload> normalized = new java.util.ArrayList<>();
        if (fallback != null && !fallback.isEmpty()) {
            for (int index = 0; index < fallback.size(); index += 1) {
                SuggestedDayPayload fallbackDay = fallback.get(index);
                normalized.add(normalizeDay(null, fallbackDay, weekTasks, weekGoal, weekFocus, allowedSubjects, dailyHours, weekNumber, index));
            }
            return normalized;
        }
        for (int index = 0; index < WEEKDAY_LABELS.size(); index += 1) {
            normalized.add(normalizeDay(null, new SuggestedDayPayload(WEEKDAY_LABELS.get(index), "", List.of()), weekTasks, weekGoal, weekFocus, allowedSubjects, dailyHours, weekNumber, index));
        }
        return normalized;
    }

    private SuggestedDayPayload normalizeDay(
        SuggestedDayPayload candidate,
        SuggestedDayPayload fallback,
        List<String> weekTasks,
        String weekGoal,
        String weekFocus,
        List<String> allowedSubjects,
        int dailyHours,
        int weekNumber,
        int dayIndex
    ) {
        String label = firstNonBlank(candidate == null ? null : normalizeDayLabel(candidate.dayLabel()), fallback == null ? null : fallback.dayLabel(), WEEKDAY_LABELS.get(Math.min(dayIndex, WEEKDAY_LABELS.size() - 1)));
        String focus = firstNonBlank(candidate == null ? null : candidate.focus(), buildLocalDayFocus(weekGoal, weekFocus, dayIndex), fallback == null ? null : fallback.focus(), weekFocus, weekGoal);
        List<String> localTasks = buildLocalDayTasks(weekTasks, candidate == null ? null : candidate.tasks(), fallback == null ? null : fallback.tasks(), allowedSubjects, dayIndex, weekGoal, weekFocus);
        List<String> tasks = normalizeStringList(candidate == null ? null : candidate.tasks(), localTasks, 5);
        if (tasks.isEmpty()) {
            tasks = localTasks;
        }
        tasks = ensureMultiSubjectDailyTasks(tasks, allowedSubjects, dayIndex, weekGoal, weekFocus);
        return new SuggestedDayPayload(label, focus, tasks.stream().limit(5).toList());
    }

    private List<String> completeWeekTasks(
        List<String> rawTasks,
        String weekGoal,
        String weekFocus,
        List<String> allowedSubjects
    ) {
        java.util.ArrayList<String> normalized = new java.util.ArrayList<>(normalizeStringList(rawTasks, List.of(), 4));
        if (!normalized.isEmpty()) {
            while (normalized.size() < 2) {
                String subject = subjectAt(allowedSubjects, normalized.size() - 1);
                String supplement = buildWeekTaskFromSubject(subject, weekGoal, weekFocus, normalized.size());
                if (!normalized.contains(supplement)) {
                    normalized.add(supplement);
                } else {
                    break;
                }
            }
            return normalized.stream().limit(4).toList();
        }
        java.util.ArrayList<String> synthesized = new java.util.ArrayList<>();
        for (int index = 0; index < Math.max(2, Math.min(4, allowedSubjects.size())); index += 1) {
            synthesized.add(buildWeekTaskFromSubject(subjectAt(allowedSubjects, index), weekGoal, weekFocus, index + 1));
        }
        return synthesized.stream().distinct().limit(4).toList();
    }

    private List<String> buildLocalDayTasks(
        List<String> weekTasks,
        List<String> candidateTasks,
        List<String> fallbackTasks,
        List<String> allowedSubjects,
        int dayIndex,
        String weekGoal,
        String weekFocus
    ) {
        java.util.ArrayList<String> tasks = new java.util.ArrayList<>();
        if (candidateTasks != null) {
            candidateTasks.stream().filter(this::isNonBlank).map(String::trim).forEach(item -> {
                if (!tasks.contains(item)) {
                    tasks.add(item);
                }
            });
        }
        List<String> sourceWeekTasks = weekTasks == null ? List.of() : weekTasks;
        if (!sourceWeekTasks.isEmpty()) {
            String mainTask = sourceWeekTasks.get(Math.min(dayIndex, sourceWeekTasks.size() - 1));
            String refinedMainTask = refineWeekTaskForDay(mainTask, dayIndex, weekGoal, weekFocus);
            if (!tasks.contains(refinedMainTask)) {
                tasks.add(0, refinedMainTask);
            }
        }
        if ((candidateTasks == null || candidateTasks.isEmpty()) && fallbackTasks != null) {
            fallbackTasks.stream().filter(this::isNonBlank).map(String::trim).forEach(item -> {
                if (tasks.size() < 3 && !tasks.contains(item) && !looksLikeTemplateFallbackTask(item)) {
                    tasks.add(item);
                }
            });
        }
        if (tasks.isEmpty()) {
            String subject = subjectAt(allowedSubjects, dayIndex);
            tasks.add(buildWeekTaskFromSubject(subject, weekGoal, weekFocus, dayIndex + 1));
        }
        while (tasks.size() < Math.min(5, Math.max(3, sourceWeekTasks.size()))) {
            String subject = subjectAt(allowedSubjects, tasks.size() + dayIndex);
            String supplement = buildWeekTaskFromSubject(subject, weekGoal, weekFocus, tasks.size() + 1);
            if (!tasks.contains(supplement)) {
                tasks.add(supplement);
            } else {
                break;
            }
        }
        return ensureMultiSubjectDailyTasks(tasks.stream().limit(5).toList(), allowedSubjects, dayIndex, weekGoal, weekFocus);
    }

    private List<String> ensureMultiSubjectDailyTasks(
        List<String> tasks,
        List<String> allowedSubjects,
        int dayIndex,
        String weekGoal,
        String weekFocus
    ) {
        List<String> normalizedSubjects = normalizeSuggestionSubjects(allowedSubjects, allowedSubjects);
        if (normalizedSubjects.size() < 2) {
            return tasks == null ? List.of() : tasks.stream().filter(this::isNonBlank).distinct().limit(5).toList();
        }

        java.util.ArrayList<String> normalizedTasks = new java.util.ArrayList<>();
        if (tasks != null) {
            tasks.stream().filter(this::isNonBlank).map(String::trim).forEach(task -> {
                if (!normalizedTasks.contains(task)) {
                    normalizedTasks.add(task);
                }
            });
        }

        java.util.ArrayList<String> targetSubjects = new java.util.ArrayList<>();
        String primarySubject = subjectAt(normalizedSubjects, dayIndex);
        targetSubjects.add(primarySubject);
        for (int index = 1; index < normalizedSubjects.size(); index += 1) {
            String candidateSubject = subjectAt(normalizedSubjects, dayIndex + index);
            if (!sameSubjectFamily(primarySubject, candidateSubject)) {
                targetSubjects.add(candidateSubject);
                break;
            }
        }
        if (targetSubjects.size() < 2) {
            return normalizedTasks.stream().limit(5).toList();
        }

        for (String subject : targetSubjects) {
            if (containsSubjectTask(normalizedTasks, subject)) {
                continue;
            }
            String supplement = buildWeekTaskFromSubject(subject, weekGoal, weekFocus, normalizedTasks.size() + 1);
            if (normalizedTasks.size() < 5) {
                normalizedTasks.add(supplement);
            } else if (!normalizedTasks.isEmpty()) {
                normalizedTasks.set(normalizedTasks.size() - 1, supplement);
            }
        }
        return normalizedTasks.stream().filter(this::isNonBlank).distinct().limit(5).toList();
    }

    private boolean containsSubjectTask(List<String> tasks, String subject) {
        if (tasks == null || tasks.isEmpty() || !isNonBlank(subject)) {
            return false;
        }
        return tasks.stream().anyMatch(task -> matchesSubjectFocus(subject, null, task));
    }

    private boolean sameSubjectFamily(String left, String right) {
        String leftFamily = subjectFamily(left, left);
        String rightFamily = subjectFamily(right, right);
        return !leftFamily.isBlank() && leftFamily.equals(rightFamily);
    }

    private String buildLocalDayFocus(String weekGoal, String weekFocus, int dayIndex) {
        return switch (Math.floorMod(dayIndex, 7)) {
            case 0 -> firstNonBlank(weekFocus, weekGoal, "启动本周重点");
            case 1 -> "把昨天的输入转成可检验的输出";
            case 2 -> "继续推进重点内容，并把前几天内容串起来";
            case 3 -> "做一次中段校准，补当天最关键的薄弱点";
            case 4 -> "把本周新学内容和练习结果接起来";
            case 5 -> "集中处理遗留难点，并整理可复用笔记";
            default -> "做周复盘，并为下周留下可连续推进的主线";
        };
    }

    private String buildWeekTaskFromSubject(String subject, String weekGoal, String weekFocus, int index) {
        return switch (Math.floorMod(index, 4)) {
            case 1 -> subject + "：结合“" + firstNonBlank(weekGoal, weekFocus, "本周目标") + "”明确本周推进范围，并细化到章节或题型";
            case 2 -> subject + "：安排一轮基础练习和错因记录，确认当前最卡的知识点";
            case 3 -> subject + "：补一次复盘整理，把本周零散内容收成可回看的清单";
            default -> subject + "：围绕本周重点做一次阶段检查，确认理解和方法是否稳定";
        };
    }

    private String deriveWeekFocusFromTasks(List<String> tasks, String weekGoal) {
        if (tasks == null || tasks.isEmpty()) {
            return weekGoal;
        }
        return firstNonBlank(tasks.get(0), weekGoal);
    }

    private String refineWeekTaskForDay(String task, int dayIndex, String weekGoal, String weekFocus) {
        String cleaned = cleanTaskText(task);
        if (!isNonBlank(cleaned)) {
            return buildLocalDayFocus(weekGoal, weekFocus, dayIndex);
        }
        return switch (Math.floorMod(dayIndex, 7)) {
            case 0 -> cleaned + "，先确定入口、范围和当天最容易卡住的点";
            case 1 -> cleaned + "，并配一组可检验的小练习或笔记输出";
            case 2 -> cleaned + "，同时和前两天相关知识点做串联";
            case 3 -> cleaned + "，顺手回看本周错因并补最薄弱的一小块";
            case 4 -> cleaned + "，再做一次小结检查吸收情况";
            case 5 -> cleaned + "，并把遗留难点整理成可复用清单";
            default -> cleaned + "，最后决定下周是否继续推进或转入回补";
        };
    }

    private boolean looksLikeTemplateFallbackTask(String task) {
        String cleaned = cleanTaskText(task);
        return cleaned.contains("回看前三天错题")
            || cleaned.contains("安排一次短时复现")
            || cleaned.contains("做一次综合小测或成组练习")
            || cleaned.contains("补一段背诵、默写、复述或公式回忆训练")
            || cleaned.contains("按") && cleaned.contains("周做一次中段校准");
    }

    private List<String> normalizeStringList(List<String> generated, List<String> fallback, int maxSize) {
        java.util.ArrayList<String> normalized = new java.util.ArrayList<>();
        if (generated != null) {
            generated.stream().filter(this::isNonBlank).map(String::trim).forEach(item -> {
                if (normalized.size() < maxSize && !normalized.contains(item)) {
                    normalized.add(item);
                }
            });
        }
        if (normalized.isEmpty() && fallback != null) {
            fallback.stream().filter(this::isNonBlank).map(String::trim).forEach(item -> {
                if (normalized.size() < maxSize && !normalized.contains(item)) {
                    normalized.add(item);
                }
            });
        }
        return normalized;
    }

    private String normalizeDate(String value, String fallback) {
        if (!isNonBlank(value)) {
            return fallback;
        }
        try {
            return LocalDate.parse(value.trim()).toString();
        } catch (Exception exception) {
            return fallback;
        }
    }

    private String normalizeDayLabel(String value) {
        if (!isNonBlank(value)) {
            return null;
        }
        String trimmed = firstNonBlank(
            extractLabeledFieldValue(value, "dayLabel", "day label", "day", "日期", "星期"),
            value
        );
        return switch (trimmed) {
            case "周一", "星期一", "礼拜一", "Mon", "MON", "Monday", "monday" -> "周一";
            case "周二", "星期二", "礼拜二", "Tue", "TUE", "Tuesday", "tuesday" -> "周二";
            case "周三", "星期三", "礼拜三", "Wed", "WED", "Wednesday", "wednesday" -> "周三";
            case "周四", "星期四", "礼拜四", "Thu", "THU", "Thursday", "thursday" -> "周四";
            case "周五", "星期五", "礼拜五", "Fri", "FRI", "Friday", "friday" -> "周五";
            case "周六", "星期六", "礼拜六", "Sat", "SAT", "Saturday", "saturday" -> "周六";
            case "周日", "星期日", "星期天", "礼拜日", "礼拜天", "Sun", "SUN", "Sunday", "sunday" -> "周日";
            default -> null;
        };
    }

    private String firstNonBlank(String... candidates) {
        if (candidates == null) {
            return "";
        }
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate.trim();
            }
        }
        return "";
    }

    private boolean isNonBlank(String value) {
        return value != null && !value.isBlank();
    }

    private String summarizePlanSuggestion(PlanSuggestionPayload suggestion) {
        if (suggestion == null) {
            return "null";
        }
        return String.format(
            Locale.ROOT,
            "targetSchool=%s,targetMajor=%s,dailyHours=%d,examDate=%s,subjects=%s,globalPlan=%d,phases=%d,weeks=%d",
            suggestion.targetSchool(),
            suggestion.targetMajor(),
            suggestion.dailyHours(),
            suggestion.examDate(),
            suggestion.examSubjects(),
            suggestion.globalPlan() == null ? 0 : suggestion.globalPlan().size(),
            suggestion.suggestedPhases() == null ? 0 : suggestion.suggestedPhases().size(),
            suggestion.futureWeeks() == null ? 0 : suggestion.futureWeeks().size()
        );
    }

    private PlanSuggestionPayload toPlanSuggestionFromStudyPlan(
        com.frontier.kaoyan.backend.studyplan.api.StudyPlanResponse studyPlan,
        StudyPlanService.PlanProposal fallbackProposal
    ) {
        com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile = studyPlan.profile();
        List<String> subjects = resolveExamSubjects(profile, fallbackProposal);
        List<com.frontier.kaoyan.backend.studyplan.api.PhaseResponse> sourcePhases = studyPlan.phases().stream()
            .sorted(java.util.Comparator.comparingInt(com.frontier.kaoyan.backend.studyplan.api.PhaseResponse::sortOrder))
            .toList();
        List<com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanResponse> sourceWeeks = studyPlan.weeklyPlans().stream()
            .sorted(java.util.Comparator.comparingInt(com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanResponse::weekIndex))
            .toList();

        List<SuggestedPhasePayload> phases = buildGeneratedPhasesFromStudyPlan(profile, subjects, sourcePhases, fallbackProposal);
        List<SuggestedWeekPayload> futureWeeks = buildGeneratedWeeksFromStudyPlan(profile, subjects, sourceWeeks, fallbackProposal);
        List<String> globalPlan = buildGeneratedGlobalPlan(profile, subjects, sourceWeeks, fallbackProposal);

        return new PlanSuggestionPayload(
            resolveTargetSchool(profile, fallbackProposal),
            resolveTargetMajor(profile, fallbackProposal),
            resolveCurrentProgress(profile, fallbackProposal),
            resolveDailyHours(profile, fallbackProposal),
            resolveExamDate(profile, fallbackProposal),
            subjects,
            globalPlan,
            phases,
            futureWeeks
        );
    }

    private List<String> buildGeneratedGlobalPlan(
        com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile,
        List<String> subjects,
        List<com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanResponse> sourceWeeks,
        StudyPlanService.PlanProposal proposal
    ) {
        List<String> allowedSubjects = normalizeSuggestionSubjects(subjects, proposal.examSubjects());
        String targetMajor = resolveTargetMajor(profile, proposal);
        String motto = resolveCurrentProgress(profile, proposal);
        int dailyHours = resolveDailyHours(profile, proposal);
        String weekFocus = sourceWeeks.isEmpty() ? String.join("、", allowedSubjects) : summarizeWeekFocus(filterAllowedSubjects(sourceWeeks.get(0).focusSubjects(), allowedSubjects), allowedSubjects);
        boolean lightLoad = dailyHours <= 4;
        return List.of(
            lightLoad
                ? String.format("围绕%s做轻量但连续的推进，优先把每天%d小时的节奏固定住，不追求一开始铺太满。", targetMajor, dailyHours)
                : String.format("围绕%s组织阶段推进顺序，先把每天%d小时稳定下来，再逐步抬高主科强度。", targetMajor, dailyHours),
            String.format("按%s并行安排，但每周只保留1-2个重点突破方向，避免任务面铺得过散。", String.join("、", allowedSubjects)),
            String.format("接下来几周优先围绕%s做连续推进，同时把\"%s\"当作稳定节奏的提醒。", weekFocus, motto)
        );
    }

    private List<SuggestedPhasePayload> buildGeneratedPhasesFromStudyPlan(
        com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile,
        List<String> subjects,
        List<com.frontier.kaoyan.backend.studyplan.api.PhaseResponse> sourcePhases,
        StudyPlanService.PlanProposal proposal
    ) {
        if (sourcePhases.isEmpty()) {
            return buildSuggestedPhases(proposal);
        }

        List<String> primarySubjects = normalizeSuggestionSubjects(subjects, proposal.examSubjects());
        int stageCount = deriveStageCount(profile, proposal);
        java.util.List<LocalDate> boundaries = buildStageBoundaries(resolveExamDate(profile, proposal), stageCount);
        return java.util.stream.IntStream.range(0, stageCount)
            .mapToObj(index -> {
                com.frontier.kaoyan.backend.studyplan.api.PhaseResponse referencePhase = sourcePhases.get(Math.min(index, sourcePhases.size() - 1));
                String stageLabel = describeStageLabel(index, stageCount);
                String title = "第" + (index + 1) + "阶段·" + stageLabel;
                String goal = switch (index) {
                    case 0 -> String.format("先把%s的主线框架搭稳，并结合“%s”这一目标把基础节奏固定下来", joinPrimarySubjects(primarySubjects), nullableLabel(referencePhase.goal(), "当前阶段要求"));
                    case 1 -> String.format("围绕%s进入专题强化，参考“%s”把输入、练习和复盘串成连续循环", joinPrimarySubjects(primarySubjects), nullableLabel(referencePhase.goal(), "当前阶段要求"));
                    default -> String.format("按考试时间倒推收口，把%s逐步切到真题、模拟和薄弱点回补，同时对齐“%s”", joinPrimarySubjects(primarySubjects), nullableLabel(referencePhase.goal(), "当前阶段要求"));
                };
                List<String> milestones = switch (index) {
                    case 0 -> List.of(
                        "先完成核心章节过线，不急着一开始就堆难题",
                        buildSubjectMilestone(primarySubjects, 0),
                        buildCriteriaMilestone(referencePhase.completionCriteria(), "每周留一次复盘，把薄弱点记录成后续周计划输入")
                    );
                    case 1 -> List.of(
                        "主科进入专题推进，优先处理最影响总分的模块",
                        buildCriteriaMilestone(referencePhase.completionCriteria(), "练习后立刻回看错题，形成可复用的纠偏清单"),
                        buildSubjectMilestone(primarySubjects, 1)
                    );
                    default -> List.of(
                        "真题与模拟交替安排，保持考试节奏感",
                        buildCriteriaMilestone(referencePhase.completionCriteria(), "错题回补要和高频考点绑定，不做零散返工"),
                        "最后阶段只保留最关键的提分动作，避免计划失焦"
                    );
                };
                return new SuggestedPhasePayload(title, boundaries.get(index).toString(), boundaries.get(index + 1).toString(), goal, milestones);
            })
            .toList();
    }

    private List<SuggestedWeekPayload> buildGeneratedWeeksFromStudyPlan(
        com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile,
        List<String> subjects,
        List<com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanResponse> sourceWeeks,
        StudyPlanService.PlanProposal proposal
    ) {
        if (sourceWeeks.isEmpty()) {
            int generatedWeekCount = deriveWeekCount(profile, proposal);
            List<String> baseSubjects = normalizeSuggestionSubjects(subjects, proposal.examSubjects());
            int dailyHours = resolveDailyHours(profile, proposal);
            return java.util.stream.IntStream.range(0, generatedWeekCount)
                .mapToObj(index -> new SuggestedWeekPayload(
                    "第" + (index + 1) + "周",
                    defaultWeekGoal(index),
                    String.format("本周围绕%s展开，保持%s小时/天的节奏，并留一次短复盘检查推进质量。", summarizeWeekFocus(baseSubjects, baseSubjects), dailyHours),
                    buildWeekActions(baseSubjects, profile, index + 1, null),
                    buildDailyPlans(baseSubjects, dailyHours, null, index + 1, defaultWeekGoal(index), profile == null ? proposal.currentProgress() : profile.currentProgress())
                ))
                .toList();
        }

        List<String> baseSubjects = normalizeSuggestionSubjects(subjects, proposal.examSubjects());
        int generatedWeekCount = deriveWeekCount(profile, proposal);
        return java.util.stream.IntStream.range(0, generatedWeekCount)
            .mapToObj(index -> {
                com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanResponse week = sourceWeeks.get(Math.min(index, sourceWeeks.size() - 1));
                List<String> weekSubjects = filterAllowedSubjects(week.focusSubjects(), baseSubjects);
                if (weekSubjects.isEmpty()) {
                    weekSubjects = baseSubjects;
                }
                String goal = buildWeekGoal(index, week.goal());
                String focus = buildWeekFocusText(week, weekSubjects, baseSubjects, resolveDailyHours(profile, proposal));
                List<String> actions = buildWeekActions(weekSubjects, profile, index + 1, week.summary());
                List<SuggestedDayPayload> dailyPlans = buildDailyPlans(weekSubjects, resolveDailyHours(profile, proposal), week.summary(), index + 1, goal, profile == null ? proposal.currentProgress() : profile.currentProgress());
                return new SuggestedWeekPayload("第" + (index + 1) + "周", goal, focus, actions, dailyPlans);
            })
            .toList();
    }

    private List<SuggestedDayPayload> buildDailyPlans(List<String> subjects, int dailyHours, String summary, int weekNumber, String weekGoal, String note) {
        List<String> normalizedSubjects = prioritizePlanSubjects(subjects == null || subjects.isEmpty() ? List.of("主线科目") : subjects, note);
        String weekAnchor = nullableLabel(weekGoal, "本周目标");
        String weekStage = switch (Math.floorMod(Math.max(weekNumber, 1) - 1, 4)) {
            case 0 -> "启动周";
            case 1 -> "推进周";
            case 2 -> "强化周";
            default -> "收束周";
        };
        java.util.ArrayList<SuggestedDayPayload> days = new java.util.ArrayList<>();
        days.add(new SuggestedDayPayload("周一", String.format("按%s启动本周主线，先把入口和难点看清", weekStage), List.of(
            String.format("%s：围绕“%s”确定本周第一块内容，先看章节入口并标出易错点", subjectAt(normalizedSubjects, 0), weekAnchor),
            String.format("%s：做一轮基础题或例题热身，判断这周起步最卡的地方", subjectAt(normalizedSubjects, 1)),
            String.format("%s：整理本周最先要推进的知识框架、题型或复习顺序", subjectAt(normalizedSubjects, 2))
        )));
        days.add(new SuggestedDayPayload("周二", String.format("围绕%s把输入转成可检验的输出", weekAnchor), List.of(
            String.format("%s：根据前一天内容补章节笔记或知识框架，明确今天要啃下的点", subjectAt(normalizedSubjects, 1)),
            String.format("%s：安排一组针对性练习，记录这周第一轮错因", subjectAt(normalizedSubjects, 2)),
            String.format("%s：补一段基础巩固，避免只顾主线忽略并行科目", subjectAt(normalizedSubjects, 3))
        )));
        days.add(new SuggestedDayPayload("周三", switch (weekStage) {
            case "启动周" -> "把本周主线推深一点，开始和前两天内容串联";
            case "推进周" -> "提高主科推进强度，把本周重点从理解推到练习";
            case "强化周" -> "开始把题型、错因和知识点绑在一起处理";
            default -> "把本周内容收束成可回看的框架，避免只会零散做题";
        }, List.of(
            String.format("%s：继续推进下一段重点内容，并和周一周二的知识点串联", subjectAt(normalizedSubjects, 2)),
            String.format("%s：完成一段限时训练、真题片段或综合小练习", subjectAt(normalizedSubjects, 0)),
            String.format("%s：补当天最容易被挤掉的一小块内容，防止节奏断档", subjectAt(normalizedSubjects, 4))
        )));
        days.add(new SuggestedDayPayload("周四", String.format("按%s做一次中段校准，防止后半周失焦", weekStage), List.of(
            String.format("%s：回看前三天错题并补本周最薄弱的1个模块", subjectAt(normalizedSubjects, 3)),
            String.format("%s：补一个高频知识点或题型的专项练习，把本周重点再压实一次", subjectAt(normalizedSubjects, 1)),
            String.format("%s：安排一次短时复现，检查这周记忆和方法是否稳定", subjectAt(normalizedSubjects, 2))
        )));
        days.add(new SuggestedDayPayload("周五", switch (weekStage) {
            case "启动周" -> "把新学内容和练习结果接起来，确认是否真正起步";
            case "推进周" -> "把本周中段积累转成更稳定的输出";
            case "强化周" -> "开始做更接近考试要求的综合检查";
            default -> "给本周收口，确认哪些内容能带进下周继续用";
        }, List.of(
            String.format("%s：做一次综合小测或成组练习，检查本周吸收情况", subjectAt(normalizedSubjects, 4)),
            String.format("%s：整理本周还没吃透的概念、公式或题型", subjectAt(normalizedSubjects, 0)),
            String.format("%s：补一段并行科目的推进，防止周末前掉队", subjectAt(normalizedSubjects, 1))
        )));
        days.add(new SuggestedDayPayload("周六", switch (weekStage) {
            case "启动周" -> "适度拉长学习链条，把本周入口真正站稳";
            case "推进周" -> "集中处理这周推进中暴露出来的卡点";
            case "强化周" -> "把重点难点和限时训练连起来做一次整合";
            default -> "把本周碎片内容收束成下周还能继续调用的材料";
        }, List.of(
            String.format("%s：集中处理本周遗留的难点、错题簇或薄弱模块", subjectAt(normalizedSubjects, 2)),
            String.format("%s：补一段背诵、默写、复述或公式回忆训练", subjectAt(normalizedSubjects, 3)),
            String.format("%s：把本周碎片内容收束成可复用笔记或清单", subjectAt(normalizedSubjects, 5))
        )));
        String sundayFocus = summary == null || summary.isBlank() ? String.format("做%s的周复盘，并给下周留出缓冲", weekStage) : "做周复盘，并把下周主线提前预热";
        java.util.ArrayList<String> sundayTasks = new java.util.ArrayList<>();
        sundayTasks.add(String.format("按%d小时/天的节奏复盘本周完成度，删掉执行性差的任务，并保留和“%s”最相关的主线", dailyHours, weekAnchor));
        sundayTasks.add(String.format("%s：回看本周累计错题或薄弱点，决定下周优先补哪一块", subjectAt(normalizedSubjects, 6)));
        sundayTasks.add(summary == null || summary.isBlank() ? String.format("结合%s整理下周优先级，保留1-2个真正的重点突破口", weekStage) : "根据本周总结微调下周顺序，先保留能连续推进的主线");
        days.add(new SuggestedDayPayload("周日", sundayFocus, sundayTasks));
        return days;
    }

    private List<String> prioritizePlanSubjects(List<String> subjects, String note) {
        List<String> normalizedSubjects = normalizeSuggestionSubjects(subjects, subjects);
        if (normalizedSubjects.isEmpty()) {
            return List.of();
        }

        java.util.ArrayList<String> prioritized = new java.util.ArrayList<>();
        List<String> weakSubjects = extractWeakSubjects(note, normalizedSubjects);
        weakSubjects.forEach(subject -> {
            if (!prioritized.contains(subject)) {
                prioritized.add(subject);
            }
        });
        normalizedSubjects.forEach(subject -> {
            if (!prioritized.contains(subject)) {
                prioritized.add(subject);
            }
        });
        return prioritized;
    }

    private List<String> extractWeakSubjects(String note, List<String> subjects) {
        if (note == null || note.isBlank() || subjects == null || subjects.isEmpty()) {
            return List.of();
        }
        String normalizedNote = simplifyForSubject(note);
        boolean mentionsWeakness = normalizedNote.contains("弱")
            || normalizedNote.contains("薄弱")
            || normalizedNote.contains("短板")
            || normalizedNote.contains("吃力")
            || normalizedNote.contains("差")
            || normalizedNote.contains("不足")
            || normalizedNote.contains("拖后腿");
        if (!mentionsWeakness) {
            return List.of();
        }

        return subjects.stream()
            .filter(subject -> matchesSubjectFocus(subject, subject, note))
            .toList();
    }

    private String subjectAt(List<String> subjects, int index) {
        if (subjects == null || subjects.isEmpty()) {
            return "主线科目";
        }
        return subjects.get(Math.floorMod(index, subjects.size()));
    }

    private int deriveStageCount(com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile, StudyPlanService.PlanProposal proposal) {
        return deriveStageCount(resolveExamDate(profile, proposal));
    }

    private int deriveStageCount(StudyPlanService.PlanProposal proposal) {
        return deriveStageCount(proposal.examDate());
    }

    private int deriveStageCount(String examDateText) {
        LocalDate examDate = LocalDate.parse(examDateText);
        long daysRemaining = Math.max(21, java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), examDate));
        if (daysRemaining <= 70) {
            return 2;
        }
        if (daysRemaining >= 220) {
            return 4;
        }
        return 3;
    }

    private int deriveWeekCount(com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile, StudyPlanService.PlanProposal proposal) {
        LocalDate examDate = LocalDate.parse(resolveExamDate(profile, proposal));
        long daysRemaining = Math.max(14, java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), examDate));
        int dailyHours = resolveDailyHours(profile, proposal);
        if (daysRemaining <= 28) {
            return 2;
        }
        if (daysRemaining <= 84 || dailyHours >= 8) {
            return 4;
        }
        if (daysRemaining >= 180 && dailyHours <= 4) {
            return 6;
        }
        return 5;
    }

    private int deriveDisplayedWeekCount(StudyPlanService.PlanProposal proposal, int stageCount) {
        LocalDate today = LocalDate.now();
        java.util.List<LocalDate> boundaries = buildStageBoundaries(proposal.examDate(), stageCount);
        if (boundaries.size() < 2) {
            return 2;
        }
        LocalDate firstStageEnd = boundaries.get(1);
        long firstStageDays = Math.max(7, java.time.temporal.ChronoUnit.DAYS.between(today, firstStageEnd) + 1);
        int derivedWeeks = (int) Math.ceil(firstStageDays / 7.0d);
        return Math.max(1, Math.min(4, derivedWeeks));
    }

    private int deriveDisplayedWeekCount(StudyPlanService.PlanProposal proposal, List<SuggestedPhasePayload> phases) {
        if (phases == null || phases.isEmpty()) {
            return deriveDisplayedWeekCount(proposal, deriveStageCount(proposal));
        }
        try {
            LocalDate today = LocalDate.now();
            LocalDate firstStageEnd = LocalDate.parse(phases.get(0).endDate());
            long firstStageDays = Math.max(7, java.time.temporal.ChronoUnit.DAYS.between(today, firstStageEnd) + 1);
            int derivedWeeks = (int) Math.ceil(firstStageDays / 7.0d);
            return Math.max(1, Math.min(4, derivedWeeks));
        } catch (Exception exception) {
            return deriveDisplayedWeekCount(proposal, deriveStageCount(proposal));
        }
    }

    private java.util.List<LocalDate> buildStageBoundaries(String examDateText, int stageCount) {
        LocalDate today = LocalDate.now();
        LocalDate examDate = LocalDate.parse(examDateText);
        long totalDays = Math.max(21, java.time.temporal.ChronoUnit.DAYS.between(today, examDate));
        java.util.ArrayList<LocalDate> boundaries = new java.util.ArrayList<>();
        boundaries.add(today);
        for (int index = 1; index < stageCount; index += 1) {
            long offset = Math.max(index * 14L, totalDays * index / stageCount);
            boundaries.add(today.plusDays(offset));
        }
        boundaries.add(examDate);
        for (int index = 1; index < boundaries.size(); index += 1) {
            if (boundaries.get(index).isBefore(boundaries.get(index - 1))) {
                boundaries.set(index, boundaries.get(index - 1));
            }
        }
        return boundaries;
    }

    private String defaultWeekGoal(int index) {
        return switch (index) {
            case 0 -> "先把本周主线跑顺，确认每天的稳定投入窗口";
            case 1 -> "开始把重点科目往前提，避免时间被零碎任务吃掉";
            case 2 -> "把新学内容、练习和复盘接到一起，形成周循环";
            case 3 -> "继续加深主线科目推进，并安排一次阶段检查";
            default -> "围绕当前主线继续推进，并给下一周留出回补空间";
        };
    }

    private List<String> buildWeekActions(List<String> subjects, com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile, int weekNumber, String summary) {
        List<String> normalizedSubjects = (subjects == null || subjects.isEmpty()) ? List.of() : subjects;
        java.util.ArrayList<String> actions = new java.util.ArrayList<>();
        for (int index = 0; index < normalizedSubjects.size(); index += 1) {
            String subject = normalizedSubjects.get(index);
            actions.add(String.format("%s：%s", subject, buildSubjectAction(subject, weekNumber)));
        }
        if (summary != null && !summary.isBlank()) {
            actions.add("本周提醒：" + summary);
        }
        if (actions.isEmpty()) {
            actions.add("先根据当前阶段目标明确本周要学到的章节范围、知识点模块和题型边界");
        }
        if (actions.size() < 3) {
            actions.add("周末留一小段时间复盘完成情况，并调整下周重点");
        }
        return actions.stream().distinct().toList();
    }

    private String buildWeekGoal(int index, String referenceGoal) {
        if (referenceGoal != null && !referenceGoal.isBlank()) {
            return index <= 1 ? "先把“" + referenceGoal + "”推进落地" : "继续围绕“" + referenceGoal + "”做收束和补强";
        }
        return defaultWeekGoal(index);
    }

    private String buildWeekFocusText(
        com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanResponse week,
        List<String> weekSubjects,
        List<String> baseSubjects,
        int dailyHours
    ) {
        String focusSummary = summarizeWeekFocus(weekSubjects, baseSubjects);
        String reference = week.focus() == null || week.focus().isBlank() ? "保持主线推进" : week.focus();
        return String.format("本周围绕%s展开，保持%s小时/天的节奏，并参考“%s”安排一次小复盘检查推进质量。", focusSummary, dailyHours, reference);
    }

    private String buildSubjectMilestone(List<String> subjects, int stageIndex) {
        String subjectText = joinPrimarySubjects(subjects);
        if (stageIndex == 0) {
            return "把" + subjectText + "的基础输入顺下来，形成能持续重复的日任务模板";
        }
        return "结合" + subjectText + "的推进情况及时调整比重，把时间让给当前最卡的模块";
    }

    private String buildCriteriaMilestone(String completionCriteria, String fallback) {
        if (completionCriteria == null || completionCriteria.isBlank()) {
            return fallback;
        }
        return "完成标志参考：" + completionCriteria;
    }

    private String buildSubjectAction(String subject, int weekNumber) {
        String normalized = subject == null ? "" : subject;
        if (normalized.contains("政治")) {
            return weekNumber <= 2 ? "先把对应章节的核心知识框架梳清，再配套选择题基础训练" : "结合练习回看易错点，逐步加强时政与主观题表达";
        }
        if (normalized.contains("英语")) {
            return weekNumber <= 2 ? "围绕词汇、长难句和阅读基础同步推进，明确本周词汇量和阅读篇目范围" : "继续做阅读输入，同时整理高频薄弱题型和长难句问题";
        }
        if (normalized.contains("数学") || normalized.contains("高数") || normalized.contains("线代") || normalized.contains("概率")) {
            return weekNumber <= 2 ? "按章节推进基础与例题，明确本周学到哪一章并确保核心方法过一遍" : "把专题训练和错题回看结合起来，围绕重点题型提升熟悉度";
        }
        if (normalized.contains("408") || normalized.contains("专业课") || normalized.contains("数据结构") || normalized.contains("组成原理") || normalized.contains("操作系统") || normalized.contains("网络")) {
            return weekNumber <= 2 ? "围绕核心章节做理解+基础题，明确本周覆盖的模块和知识点边界" : "开始做跨章节整合，强化常考模块之间的联系和综合题思路";
        }
        return "围绕当前重点做稳定推进，尽量细化到章节范围、知识点模块和需要回补的薄弱点";
    }

    private String describeStageLabel(int index, int total) {
        if (total <= 1) {
            return "主线推进";
        }
        if (index == 0) {
            return "框架搭建";
        }
        if (index == total - 1) {
            return "冲刺收口";
        }
        return "强化推进";
    }

    private String joinPrimarySubjects(List<String> subjects) {
        return subjects.stream().reduce((left, right) -> left + "、" + right).orElse("核心科目");
    }

    private String summarizeWeekFocus(List<String> focusSubjects, List<String> fallbackSubjects) {
        List<String> source = focusSubjects == null || focusSubjects.isEmpty() ? fallbackSubjects : focusSubjects;
        return source.stream().limit(2).reduce((left, right) -> left + "和" + right).orElse("当前主线科目");
    }

    private List<SuggestedPhasePayload> buildSuggestedPhases(StudyPlanService.PlanProposal proposal) {
        List<String> subjects = normalizeSuggestionSubjects(proposal.examSubjects(), proposal.examSubjects());
        int stageCount = deriveStageCount(proposal);
        java.util.List<LocalDate> boundaries = buildStageBoundaries(proposal.examDate(), stageCount);
        return java.util.stream.IntStream.range(0, stageCount)
            .mapToObj(index -> {
                String stageLabel = describeStageLabel(index, stageCount);
                String title = stageCount == 2
                    ? (index == 0 ? "强化准备阶段" : "冲刺收口阶段")
                    : "第" + (index + 1) + "阶段·" + stageLabel;
                String goal = switch (index) {
                    case 0 -> "先搭稳知识框架和日常节奏，明确这一阶段的主线科目与薄弱点";
                    case 1 -> stageCount == 2
                        ? "围绕真题、套卷和核心薄弱点做集中收口，避免分散用力"
                        : "按主科优先推进专题、练习和错题回补，逐步抬高强度";
                    default -> index == stageCount - 1
                        ? "围绕真题、模拟和查漏补缺收口，把时间集中在最影响提分的内容上"
                        : "把基础输入和强化训练接起来，形成稳定的阶段推进闭环";
                };
                List<String> checklist = switch (index) {
                    case 0 -> List.of("梳理核心知识框架", "围绕" + joinPrimarySubjects(subjects) + "建立稳定日练", "明确各科薄弱点");
                    case 1 -> stageCount == 2
                        ? List.of("按周做整套模拟或真题组合", "回看高频错题并形成回补顺序", "压缩低价值任务，保证主线先完成")
                        : List.of("主科专题突破", "错题二次归类", "周复盘调整比重");
                    default -> index == stageCount - 1
                        ? List.of("按周做整套模拟", "回看高频错题", "压缩低价值任务")
                        : List.of("把新学、练习和复盘串成闭环", "给主线科目提升时间占比", "阶段末做一次质量检查");
                };
                return new SuggestedPhasePayload(
                    title,
                    boundaries.get(index).toString(),
                    boundaries.get(index + 1).toString(),
                    goal,
                    checklist
                );
            })
            .toList();
    }

    private List<String> normalizeSuggestionSubjects(List<String> preferredSubjects, List<String> fallbackSubjects) {
        List<String> source = preferredSubjects == null || preferredSubjects.isEmpty() ? fallbackSubjects : preferredSubjects;
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        return source.stream().filter(subject -> subject != null && !subject.isBlank()).distinct().toList();
    }

    private List<String> filterAllowedSubjects(List<String> candidateSubjects, List<String> allowedSubjects) {
        if (allowedSubjects == null || allowedSubjects.isEmpty()) {
            return List.of();
        }
        if (candidateSubjects == null || candidateSubjects.isEmpty()) {
            return List.of();
        }
        return candidateSubjects.stream()
            .filter(subject -> subject != null && !subject.isBlank())
            .filter(subject -> allowedSubjects.stream().anyMatch(allowed -> matchesSubjectFocus(allowed, subject, subject)))
            .distinct()
            .toList();
    }

    private ReviewSummaryPayload buildReviewSummary(String userId) {
        com.frontier.kaoyan.backend.studyplan.api.StudyPlanResponse studyPlan = studyPlanService.getStudyPlan(userId);
        if (studyPlan.plan() == null || studyPlan.tasks().isEmpty()) {
            return null;
        }

        LocalDate today = currentDate();
        LocalDate weekStart = today.with(DayOfWeek.MONDAY);
        LocalDate weekEnd = weekStart.plusDays(6);
        List<com.frontier.kaoyan.backend.studyplan.api.TaskResponse> todayTasks = studyPlan.tasks().stream()
            .filter(this::isReviewCountedTask)
            .filter(task -> today.toString().equals(task.date()))
            .toList();
        List<com.frontier.kaoyan.backend.studyplan.api.TaskResponse> weekTasks = studyPlan.tasks().stream()
            .filter(this::isReviewCountedTask)
            .filter(task -> {
                LocalDate taskDate = LocalDate.parse(task.date());
                return !taskDate.isBefore(weekStart) && !taskDate.isAfter(weekEnd);
            })
            .toList();
        List<String> weeklyFocusSubjects = resolveWeeklyFocusSubjects(studyPlan, today);
        long completedDurationTaskCount = todayTasks.stream().filter(task -> task.completed() && task.duration() != null).count();
        long completedFocusTaskCount = weeklyFocusSubjects.isEmpty() ? 0 : todayTasks.stream()
            .filter(com.frontier.kaoyan.backend.studyplan.api.TaskResponse::completed)
            .filter(task -> matchesAnyFocusSubject(weeklyFocusSubjects, task.subject(), task.title()))
            .count();
        int completedMinutes = todayTasks.stream()
            .filter(com.frontier.kaoyan.backend.studyplan.api.TaskResponse::completed)
            .map(com.frontier.kaoyan.backend.studyplan.api.TaskResponse::duration)
            .filter(java.util.Objects::nonNull)
            .mapToInt(Integer::intValue)
            .sum();
        int plannedDailyMinutes = studyPlan.profile() == null || studyPlan.profile().dailyHours() <= 0
            ? 0
            : studyPlan.profile().dailyHours() * 60;
        int todayCompleted = (int) todayTasks.stream().filter(com.frontier.kaoyan.backend.studyplan.api.TaskResponse::completed).count();
        int weekCompleted = (int) weekTasks.stream().filter(com.frontier.kaoyan.backend.studyplan.api.TaskResponse::completed).count();
        int completionScore = todayTasks.isEmpty() ? 0 : Math.round(todayCompleted * 100f / todayTasks.size());
        int durationScore = plannedDailyMinutes <= 0 ? 0 : Math.min(100, Math.round(completedMinutes * 100f / plannedDailyMinutes));
        int executionScore = plannedDailyMinutes > 0
            ? Math.round(completionScore * 0.65f + durationScore * 0.35f)
            : completionScore;
        long highPriorityTotal = todayTasks.stream().filter(task -> "high".equals(task.priority())).count();
        long highPriorityDone = todayTasks.stream().filter(task -> "high".equals(task.priority()) && task.completed()).count();
        long highPriorityPending = Math.max(0L, highPriorityTotal - highPriorityDone);
        int highPriorityScore = highPriorityTotal == 0 ? executionScore : Math.round(highPriorityDone * 100f / highPriorityTotal);
        int rhythmScore = plannedDailyMinutes > 0
            ? Math.round(highPriorityScore * 0.7f + durationScore * 0.3f)
            : (highPriorityTotal == 0 ? Math.min(100, executionScore + 10) : highPriorityScore);
        long completedCoveredFocusSubjects = weeklyFocusSubjects.isEmpty() ? 0 : weeklyFocusSubjects.stream()
            .filter(subject -> todayTasks.stream().anyMatch(task -> task.completed() && matchesSubjectFocus(subject, task.subject(), task.title())))
            .count();
        float focusedTaskRatio = todayCompleted == 0 ? 0f : (float) completedFocusTaskCount / todayCompleted;
        float focusSubjectCoverageRatio = weeklyFocusSubjects.isEmpty() ? 0f : (float) completedCoveredFocusSubjects / weeklyFocusSubjects.size();
        int focusCoverageScore = todayTasks.isEmpty() || weeklyFocusSubjects.isEmpty()
            ? 0
            : Math.min(100, Math.round(focusedTaskRatio * 40f + focusSubjectCoverageRatio * 60f));
        String weeklyFocusText = weeklyFocusSubjects.isEmpty() ? "未配置本周重点科目" : String.join("、", weeklyFocusSubjects);
        int todayPending = Math.max(0, todayTasks.size() - todayCompleted);
        long completedTasksWithoutDuration = Math.max(0L, todayCompleted - completedDurationTaskCount);
        List<String> missedFocusSubjects = weeklyFocusSubjects.stream()
            .filter(subject -> todayTasks.stream().noneMatch(task -> task.completed() && matchesSubjectFocus(subject, task.subject(), task.title())))
            .toList();
        String executionComment = plannedDailyMinutes > 0
            ? String.format(
                "今日完成%d/%d，本周完成%d/%d；已完成任务累计时长%d分钟，占计划时长约%d%%。%s",
                todayCompleted,
                todayTasks.size(),
                weekCompleted,
                weekTasks.size(),
                completedMinutes,
                durationScore,
                todayPending == 0
                    ? "今天任务基本收口，执行闭环相对完整。"
                    : durationScore >= 80
                        ? String.format("投入不低，但还有%d项任务没真正收口。", todayPending)
                        : String.format("完成和时长都还有提升空间，当前还积压%d项未完成任务。", todayPending)
            )
            : String.format(
                "今日完成%d/%d，本周完成%d/%d。%s",
                todayCompleted,
                todayTasks.size(),
                weekCompleted,
                weekTasks.size(),
                todayPending == 0
                    ? "今天任务基本收口，执行闭环相对完整。"
                    : String.format("当前还有%d项任务未完成，需要尽快明确去留。", todayPending)
            );
        String rhythmComment;
        if (highPriorityTotal == 0) {
            rhythmComment = plannedDailyMinutes > 0
                ? String.format(
                    "今日高优先级任务不多，重点看是否保持稳定学习时段；当前已完成任务累计%d/%d分钟。%s",
                    completedMinutes,
                    plannedDailyMinutes,
                    completedTasksWithoutDuration > 0
                        ? String.format("另有%d项已完成任务未记录时长，节奏判断还不够完整。", completedTasksWithoutDuration)
                        : "当前节奏数据相对完整。"
                )
                : "今日高优先级任务不多，重点看是否保持稳定学习时段。";
        } else if (plannedDailyMinutes > 0) {
            rhythmComment = String.format(
                "高优先级任务完成%d/%d；已完成任务累计时长%d/%d分钟。%s",
                highPriorityDone,
                highPriorityTotal,
                completedMinutes,
                plannedDailyMinutes,
                highPriorityPending == 0
                    ? "主线任务优先级守住了。"
                    : durationScore >= 80
                        ? String.format("投入足够，但仍有%d个高优先级任务待收口。", highPriorityPending)
                        : String.format("高优先级任务还有%d个未完成，明天容易继续被拖延。", highPriorityPending)
            );
        } else {
            rhythmComment = String.format(
                "高优先级任务完成%d/%d。%s",
                highPriorityDone,
                highPriorityTotal,
                highPriorityPending == 0
                    ? "主线任务优先级守住了。"
                    : String.format("还有%d个高优先级任务未完成，需要优先处理。", highPriorityPending)
            );
        }
        String focusComment = weeklyFocusSubjects.isEmpty()
            ? "当前周计划未配置重点科目，建议先补齐这一周的重点方向。"
            : String.format(
                "本周重点科目是%s，今天已完成相关任务%d项，实际推进%d/%d个重点科目。%s",
                weeklyFocusText,
                completedFocusTaskCount,
                completedCoveredFocusSubjects,
                weeklyFocusSubjects.size(),
                missedFocusSubjects.isEmpty()
                    ? "重点科目今天都有触达，主线没有明显跑偏。"
                    : String.format("仍有%s今天没有推进，后半周要补回。", summarizeSubjects(missedFocusSubjects, 3))
            );

        return new ReviewSummaryPayload(
            "今日复盘",
            List.of(
                new ReviewDimensionPayload("执行度", executionScore, executionComment),
                new ReviewDimensionPayload("节奏质量", rhythmScore, rhythmComment),
                new ReviewDimensionPayload("重点覆盖度", focusCoverageScore, focusComment)
            ),
            buildReviewStrengths(executionScore, durationScore, todayPending, highPriorityDone, highPriorityTotal, completedCoveredFocusSubjects, weeklyFocusSubjects.size()),
            buildReviewRisks(executionScore, durationScore, todayPending, highPriorityPending, completedTasksWithoutDuration, missedFocusSubjects),
            buildReviewNextSteps(todayPending, highPriorityPending, completedTasksWithoutDuration, missedFocusSubjects)
        );
    }

    private List<String> buildReviewStrengths(
        int executionScore,
        int durationScore,
        int todayPending,
        long highPriorityDone,
        long highPriorityTotal,
        long coveredFocusSubjects,
        int weeklyFocusSubjectTotal
    ) {
        List<String> strengths = new ArrayList<>();
        if (coveredFocusSubjects > 0 && weeklyFocusSubjectTotal > 0) {
            strengths.add(String.format("今天没有完全偏离主线，至少推进了%d/%d个本周重点科目。", coveredFocusSubjects, weeklyFocusSubjectTotal));
        }
        if (durationScore >= 100) {
            strengths.add("今日投入时长已经达到计划线，说明学习启动能力是在线的。");
        } else if (durationScore >= 80) {
            strengths.add("今日投入时长基本达标，后续更适合把精力放在收口和固化上。");
        }
        if (highPriorityTotal > 0 && highPriorityDone > 0) {
            strengths.add(String.format("高优先级任务已经完成%d项，说明你有在先保主线，而不是只做边缘任务。", highPriorityDone));
        }
        if (strengths.isEmpty() && executionScore >= 60) {
            strengths.add("今天至少推进了计划中的一部分，节奏没有完全断掉。");
        }
        if (strengths.isEmpty()) {
            strengths.add("你愿意主动复盘，这本身就是开始纠偏的信号。");
        }
        if (strengths.size() < 3 && todayPending == 0) {
            strengths.add("今天任务基本收口，没有把太多未完成项继续压到明天。");
        }
        if (strengths.size() < 3) {
            strengths.add("虽然还有调整空间，但今天的数据已经足够支持下一步做针对性优化。");
        }
        return strengths.stream().limit(3).toList();
    }

    private List<String> buildReviewRisks(
        int executionScore,
        int durationScore,
        int todayPending,
        long highPriorityPending,
        long tasksWithoutDuration,
        List<String> missedFocusSubjects
    ) {
        List<String> risks = new ArrayList<>();
        if (todayPending > 0) {
            risks.add(durationScore >= 80
                ? String.format("今天投入不低，但还有%d项任务没收口，容易出现“学了不少、落地不够”的感觉。", todayPending)
                : String.format("今天还有%d项任务未完成，任务堆叠会继续拉低后面几天的执行感。", todayPending));
        }
        if (highPriorityPending > 0) {
            risks.add(String.format("仍有%d个高优先级任务未完成，如果继续后压，主线推进会先受影响。", highPriorityPending));
        }
        if (!missedFocusSubjects.isEmpty()) {
            risks.add(String.format("本周重点科目里的%s今天还没推进，后半周补起来会更被动。", summarizeSubjects(missedFocusSubjects, 3)));
        }
        if (tasksWithoutDuration > 0 && risks.size() < 3) {
            risks.add(String.format("有%d项已完成任务未记录学习时长，后续判断真实节奏时会少一块依据。", tasksWithoutDuration));
        }
        if (risks.isEmpty()) {
            risks.add(executionScore >= 80
                ? "整体状态不差，但仍要警惕把复盘放到很晚，影响第二天启动。"
                : "当前没有明显单点风险，但仍要持续盯住主线任务的优先级。");
        }
        return risks.stream().limit(3).toList();
    }

    private List<String> buildReviewNextSteps(
        int todayPending,
        long highPriorityPending,
        long tasksWithoutDuration,
        List<String> missedFocusSubjects
    ) {
        List<String> nextSteps = new ArrayList<>();
        nextSteps.add(highPriorityPending > 0
            ? String.format("明天开场先收掉%d个高优先级未完成项中的至少1个，再处理补充任务。", highPriorityPending)
            : "明天开场先完成一个最高优先级任务，再处理补充任务。");
        if (todayPending > 0) {
            nextSteps.add(String.format("把今天剩下的%d项未完成任务逐个判断：延期、拆小，或直接删除，不要继续堆在今天。", todayPending));
        } else if (!missedFocusSubjects.isEmpty()) {
            nextSteps.add(String.format("下一次学习优先补上%s，避免本周重点只在计划里出现。", summarizeSubjects(missedFocusSubjects, 3)));
        } else {
            nextSteps.add("继续保留10-20%的弹性时间，专门处理拖延和回补。");
        }
        if (tasksWithoutDuration > 0) {
            nextSteps.add(String.format("后续把那%d项已完成但未记录时长的任务顺手补记，复盘会更容易看出真实节奏。", tasksWithoutDuration));
        } else if (!missedFocusSubjects.isEmpty()) {
            nextSteps.add("安排重点科目时优先放到精力最稳定的时段，别让边缘任务先占位。");
        } else {
            nextSteps.add("如果明天仍有回补任务，记得只预留少量缓冲，不要把整天重新塞满。");
        }
        return nextSteps.stream().limit(3).toList();
    }

    private String summarizeSubjects(List<String> subjects, int limit) {
        if (subjects == null || subjects.isEmpty()) {
            return "暂无数据支持";
        }
        List<String> picked = subjects.stream().limit(Math.max(1, limit)).toList();
        String joined = String.join("、", picked);
        return subjects.size() > picked.size() ? joined + "等" : joined;
    }

    private String buildReviewContext(String userId, ReviewSummaryPayload summary) {
        com.frontier.kaoyan.backend.studyplan.api.StudyPlanResponse studyPlan = studyPlanService.getStudyPlan(userId);
        LocalDate today = currentDate();
        LocalDate weekStart = today.with(DayOfWeek.MONDAY);
        LocalDate weekEnd = weekStart.plusDays(6);
        List<com.frontier.kaoyan.backend.studyplan.api.TaskResponse> todayTasks = studyPlan.tasks().stream()
            .filter(this::isReviewCountedTask)
            .filter(task -> today.toString().equals(task.date()))
            .toList();
        List<com.frontier.kaoyan.backend.studyplan.api.TaskResponse> weekTasks = studyPlan.tasks().stream()
            .filter(this::isReviewCountedTask)
            .filter(task -> {
                LocalDate taskDate = LocalDate.parse(task.date());
                return !taskDate.isBefore(weekStart) && !taskDate.isAfter(weekEnd);
            })
            .toList();
        int completedMinutes = todayTasks.stream()
            .filter(com.frontier.kaoyan.backend.studyplan.api.TaskResponse::completed)
            .map(com.frontier.kaoyan.backend.studyplan.api.TaskResponse::duration)
            .filter(java.util.Objects::nonNull)
            .mapToInt(Integer::intValue)
            .sum();
        long completedDurationTaskCount = todayTasks.stream().filter(task -> task.completed() && task.duration() != null).count();
        String dimensions = summary.dimensions().stream()
            .map(item -> item.title() + item.score() + "分: " + item.comment())
            .reduce((left, right) -> left + "\n" + right)
            .orElse("");
        String todayFacts = todayTasks.isEmpty()
            ? "- 今日没有记录到任务"
            : todayTasks.stream()
                .map(task -> String.format("- %s | 科目:%s | 优先级:%s | 时长:%s | 状态:%s", task.title(), nullableLabel(task.subject(), "未标注"), nullableLabel(task.priority(), "未标注"), task.duration() == null ? "未记录" : task.duration() + "分钟", task.completed() ? "已完成" : "未完成"))
                .reduce((left, right) -> left + "\n" + right)
                .orElse("- 今日没有记录到任务");
        List<String> weeklyFocusSubjects = resolveWeeklyFocusSubjects(studyPlan, today);
        String weeklyFocus = weeklyFocusSubjects.isEmpty() ? "未配置本周重点" : String.join("、", weeklyFocusSubjects);
        return "请基于以下真实学习规划数据生成复盘。只能使用下面明确提供的事实，不得编造任何未给出的时间段、连续学习时长、休息安排、错误率、效率变化、学科切换成本、情绪状态或其他细节；如果数据不足，请直接说明“暂无数据支持”。\n"
            + "输出要求：先给一句总判断；再按执行度、节奏质量、重点覆盖度分别点评；最后给3条建议。不要生成虚构的时间表或额外数字。\n"
            + summary.periodLabel() + "\n"
            + dimensions + "\n"
            + "本周任务总数: " + weekTasks.size() + "\n"
            + "本周重点科目: " + weeklyFocus + "\n"
            + "今日已完成且记录时长的任务数: " + completedDurationTaskCount + "/" + todayTasks.size() + "\n"
            + "今日已完成任务累计时长: " + completedMinutes + "分钟\n"
            + "今日任务清单:\n"
            + todayFacts;
    }

    private boolean isReviewCountedTask(com.frontier.kaoyan.backend.studyplan.api.TaskResponse task) {
        return task != null && !com.frontier.kaoyan.backend.studyplan.StudyTaskType.DAILY_FOCUS.equals(task.taskType());
    }

    private LocalDate currentDate() {
        return Instant.ofEpochMilli(clockProvider.now()).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private List<String> resolveWeeklyFocusSubjects(com.frontier.kaoyan.backend.studyplan.api.StudyPlanResponse studyPlan, LocalDate date) {
        if (studyPlan.weeklyPlans() == null || studyPlan.weeklyPlans().isEmpty()) {
            return List.of();
        }

        return studyPlan.weeklyPlans().stream()
            .filter(week -> isDateWithinWeek(date, week.startDate(), week.endDate()))
            .findFirst()
            .map(com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanResponse::focusSubjects)
            .filter(subjects -> subjects != null && !subjects.isEmpty())
            .orElseGet(() -> studyPlan.weeklyPlans().stream()
                .map(com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanResponse::focusSubjects)
                .filter(subjects -> subjects != null && !subjects.isEmpty())
                .findFirst()
                .orElse(List.of()));
    }

    private boolean isDateWithinWeek(LocalDate date, String startDateText, String endDateText) {
        if (startDateText == null || endDateText == null || startDateText.isBlank() || endDateText.isBlank()) {
            return false;
        }
        try {
            LocalDate startDate = LocalDate.parse(startDateText);
            LocalDate endDate = LocalDate.parse(endDateText);
            return !date.isBefore(startDate) && !date.isAfter(endDate);
        } catch (Exception exception) {
            return false;
        }
    }

    private boolean matchesAnyFocusSubject(List<String> focusSubjects, String taskSubject, String taskTitle) {
        return focusSubjects.stream().anyMatch(subject -> matchesSubjectFocus(subject, taskSubject, taskTitle));
    }

    private String buildSchoolRecommendationContext(String userId, String userMessage, ProfileHintRequest profileHint) {
        com.frontier.kaoyan.backend.studyplan.api.StudyPlanResponse studyPlan = studyPlanService.getStudyPlan(userId);
        com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile = studyPlan.profile();
        String targetSchool = profileHint != null && profileHint.targetSchool() != null && !profileHint.targetSchool().isBlank()
            ? profileHint.targetSchool().trim()
            : profile == null ? "未明确" : nullableLabel(profile.targetSchool(), "未明确");
        String targetMajor = profileHint != null && profileHint.targetMajor() != null && !profileHint.targetMajor().isBlank()
            ? profileHint.targetMajor().trim()
            : profile == null ? "未明确" : nullableLabel(profile.targetMajor(), "未明确");
        String examSubjects = profile == null || profile.examSubjects() == null || profile.examSubjects().isEmpty()
            ? "未明确"
            : String.join("、", profile.examSubjects());
        String note = profile == null ? "未明确" : nullableLabel(profile.currentProgress(), "未明确");
        String dailyHours = profile == null || profile.dailyHours() <= 0 ? "未明确" : profile.dailyHours() + "小时/天";
        String examDate = profile == null ? "未明确" : nullableLabel(profile.examDate(), "未明确");

        return SCHOOL_RECOMMENDATION_CONTEXT + "\n"
            + "已知用户信息:\n"
            + "- 目标院校: " + targetSchool + "\n"
            + "- 目标专业: " + targetMajor + "\n"
            + "- 考试科目: " + examSubjects + "\n"
            + "- 学习备注: " + note + "\n"
            + "- 每日时长: " + dailyHours + "\n"
            + "- 考试时间: " + examDate + "\n"
            + "- 用户本轮问题: " + nullableLabel(userMessage, "未提供") + "\n"
            + "输出要求:\n"
            + "1. 先用1-2句话概括推荐思路和选档依据。\n"
            + "2. 按冲刺、稳妥、保底三档分节推荐，每档可推荐1-3所学校。\n"
            + "3. 每所学校必须包含以下要素：\n"
            + "   - 适配原因：结合用户已知信息说明为什么推荐这所学校。\n"
            + "   - 历年数据：给出近1-2年复试线/国家线、报录比、招生人数等关键数据，必须标注年份；不确定的数据标注（参考值，请以研招网/校方官网为准）；无法确认的写「暂无公开数据」。\n"
            + "   - 主要风险：录取难度、竞争激烈程度、复试淘汰率等。\n"
            + "   - 适合的考生画像：什么背景和情况的考生更适合报考。\n"
            + "4. 如果信息不足，最后补一个「还需要补充的信息」小节，列出影响推荐准确性的关键缺失项。\n"
            + "5. 严禁编造任何数据——没有把握的数字一律不写，宁可标注「暂无公开数据」也不能凭空捏造。";
    }

    private String nullableLabel(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private String resolveTargetSchool(com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile, StudyPlanService.PlanProposal proposal) {
        if (proposal.explicitTargetSchool()) {
            return proposal.targetSchool();
        }
        return nullableLabel(profile == null ? null : profile.targetSchool(), proposal.targetSchool());
    }

    private String resolveTargetMajor(com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile, StudyPlanService.PlanProposal proposal) {
        if (proposal.explicitTargetMajor()) {
            return proposal.targetMajor();
        }
        return nullableLabel(profile == null ? null : profile.targetMajor(), proposal.targetMajor());
    }

    private String resolveCurrentProgress(com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile, StudyPlanService.PlanProposal proposal) {
        if (proposal.explicitCurrentProgress()) {
            return proposal.currentProgress();
        }
        return nullableLabel(profile == null ? null : profile.currentProgress(), proposal.currentProgress());
    }

    private int resolveDailyHours(com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile, StudyPlanService.PlanProposal proposal) {
        if (proposal.explicitDailyHours()) {
            return proposal.dailyHours();
        }
        return profile != null && profile.dailyHours() > 0 ? profile.dailyHours() : proposal.dailyHours();
    }

    private String resolveExamDate(com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile, StudyPlanService.PlanProposal proposal) {
        if (proposal.explicitExamDate()) {
            return proposal.examDate();
        }
        return nullableLabel(profile == null ? null : profile.examDate(), proposal.examDate());
    }

    private List<String> resolveExamSubjects(com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse profile, StudyPlanService.PlanProposal proposal) {
        if (proposal.explicitExamSubjects()) {
            return proposal.examSubjects();
        }
        return profile == null || profile.examSubjects() == null || profile.examSubjects().isEmpty() ? proposal.examSubjects() : profile.examSubjects();
    }

    private boolean matchesSubjectFocus(String focusSubject, String taskSubject, String taskTitle) {
        String focusFamily = subjectFamily(focusSubject, focusSubject);
        String taskFamily = subjectFamily(taskSubject, taskTitle);
        if (!focusFamily.isBlank() && focusFamily.equals(taskFamily)) {
            return true;
        }
        String normalizedFocus = simplifyForSubject(focusSubject);
        String normalizedTaskSubject = simplifyForSubject(taskSubject);
        String normalizedTaskTitle = simplifyForSubject(taskTitle);
        return (!normalizedFocus.isBlank() && normalizedTaskSubject.contains(normalizedFocus))
            || (!normalizedFocus.isBlank() && normalizedTaskTitle.contains(normalizedFocus));
    }

    private String subjectFamily(String subject, String title) {
        String combined = simplifyForSubject((subject == null ? "" : subject) + " " + (title == null ? "" : title));
        if (combined.contains("英语") || combined.contains("单词") || combined.contains("阅读") || combined.contains("翻译") || combined.contains("作文")) {
            return "english";
        }
        if (combined.contains("数学") || combined.contains("高数") || combined.contains("线代") || combined.contains("概率论")) {
            return "math";
        }
        if (combined.contains("408") || combined.contains("专业课") || combined.contains("数据结构") || combined.contains("计算机组成原理") || combined.contains("计组") || combined.contains("操作系统") || combined.contains("计算机网络")) {
            return "major408";
        }
        if (combined.contains("政治")) {
            return "politics";
        }
        return combined;
    }

    private String simplifyForSubject(String value) {
        return value == null ? "" : value.replaceAll("[^A-Za-z0-9\\u4e00-\\u9fa5]", "").toLowerCase(Locale.ROOT);
    }

    private String fallbackMoodType(String content) {
        String normalized = content == null ? "" : content.trim().toLowerCase(Locale.ROOT);
        if (normalized.matches(".*(不开心|不高兴|难过|伤心|失落|低落|沮丧|郁闷|委屈|压抑|难受|不舒服|sad|down|upset|unhappy|depressed|frustrated|disappointed).*")) {
            return "stressed";
        }
        if (normalized.matches(".*(焦虑|担心|害怕|紧张|慌|心慌|没底|anxious|worried|nervous|afraid).*")) {
            return "anxious";
        }
        if (normalized.matches(".*(压力|崩溃|累|疲惫|疲倦|烦|烦躁|撑不住|压得喘不过气|stress|stressed|overwhelmed|exhausted|burnt).*")) {
            return "stressed";
        }
        if (normalized.matches(".*(困惑|迷茫|不知道|纠结|复杂|好复杂|心里乱|乱糟糟|说不清|confused|lost|uncertain|unsure).*")) {
            return "confused";
        }
        if (normalized.matches(".*(开心|高兴|满意|轻松|快乐|有希望|happy|great|good|proud|relieved|calm).*")) {
            return "happy";
        }
        return "neutral";
    }

    private ChatIntentAnalysis analyzeIntent(String scene, List<ChatResponder.ConversationMessage> historyMessages) {
        if (ChatScene.MOOD.equals(scene)) {
            return ChatIntentAnalysis.none();
        }

        ChatResponder.ConversationMessage latestUserMessage = historyMessages.stream()
            .filter(message -> "user".equals(message.role()))
            .reduce((first, second) -> second)
            .orElse(null);
        String latestUserContent = latestUserMessage == null ? "" : latestUserMessage.content();

        ChatIntentAnalysis analysis = chatResponder.analyzeIntent(new ChatResponder.IntentRequest(scene, historyMessages));
        if (analysis != null) {
            ChatIntentAnalysis explicitFallback = explicitIntentFallback(latestUserContent);
            if (!analysis.equals(explicitFallback) && !ChatIntentAnalysis.none().equals(explicitFallback)) {
                ChatIntentAnalysis merged = new ChatIntentAnalysis(
                    analysis.candidateProfile() || explicitFallback.candidateProfile(),
                    analysis.planSuggestion() || explicitFallback.planSuggestion(),
                    analysis.reviewSummary() || explicitFallback.reviewSummary()
                );
                log.info(
                    "chat_intent_merged scene={} latestUserMessage={} modelIntent={} explicitFallback={} mergedIntent={}",
                    scene,
                    latestUserContent,
                    summarizeIntent(analysis),
                    summarizeIntent(explicitFallback),
                    summarizeIntent(merged)
                );
                return merged;
            }
            return analysis;
        }

        log.warn("chat_intent_fallback_used scene={} latestUserMessage={}", scene, latestUserContent);
        return fallbackIntentAnalysis(latestUserContent);
    }

    private ChatIntentAnalysis fallbackIntentAnalysis(String userMessage) {
        return new ChatIntentAnalysis(
            looksLikeCandidateProfileRequest(userMessage),
            looksLikePlanSuggestionRequest(userMessage),
            studyPlanService.looksLikeReviewMessage(userMessage)
        );
    }

    private ChatIntentAnalysis explicitIntentFallback(String userMessage) {
        return new ChatIntentAnalysis(
            looksLikeExplicitCandidateProfileRequest(userMessage),
            looksLikeExplicitPlanSuggestionRequest(userMessage),
            looksLikeExplicitReviewSummaryRequest(userMessage)
        );
    }

    private boolean looksLikeExplicitCandidateProfileRequest(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return false;
        }

        String normalized = userMessage.trim();
        String lower = normalized.toLowerCase(Locale.ROOT);
        return normalized.contains("目标院校")
            || normalized.contains("目标专业")
            || normalized.matches(".*(?:报考|考|申请).*(?:大学|学院|学校|研究所).*(?:专业).*")
            || lower.matches(".*(?:apply\s+to|target\s+school|target\s+major).*" );
    }

    private boolean looksLikeExplicitPlanSuggestionRequest(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return false;
        }

        String normalized = userMessage.trim();
        String lower = normalized.toLowerCase(Locale.ROOT);
        return normalized.contains("学习规划")
            || normalized.contains("备考计划")
            || normalized.contains("学习计划")
            || normalized.contains("复习计划")
            || normalized.contains("备考规划")
            || normalized.contains("复习规划")
            || normalized.contains("阶段安排")
            || normalized.contains("周计划")
            || normalized.contains("时间安排")
            || normalized.contains("学习方案")
            || normalized.contains("备考方案")
            || normalized.contains("复习方案")
            || normalized.contains("学习路线")
            || normalized.contains("备考路线")
            || normalized.contains("怎么学")
            || normalized.contains("如何准备")
            || normalized.contains("帮我规划")
            || normalized.contains("帮我安排")
            || normalized.contains("帮我制定")
            || normalized.contains("帮我设计")
            || normalized.matches(".*(?:给我|帮我|请).*(?:计划|规划|安排|方案|路线).*")
            || normalized.matches(".*(?:计划|规划|安排|方案|路线).*(?:怎么做|怎么学|怎么准备).*")
            || lower.contains("study plan")
            || lower.contains("study schedule")
            || lower.contains("prep plan")
            || lower.contains("study roadmap")
            || lower.contains("learning plan")
            || lower.matches(".*(?:plan|schedule|roadmap).*(?:for me|please).*")
            || lower.contains("how should i study");
    }

    private boolean looksLikeExplicitReviewSummaryRequest(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return false;
        }

        String normalized = userMessage.trim();
        return normalized.contains("复盘") || normalized.contains("总结") || normalized.contains("回顾");
    }

    private String buildSuggestionContext(String userId, String userMessage, StudyPlanService.PlanProposal proposal) {
        com.frontier.kaoyan.backend.studyplan.api.StudyPlanResponse studyPlan = studyPlanService.getStudyPlan(userId);
        List<String> allowedSubjects = studyPlan.profile() == null || studyPlan.profile().examSubjects() == null || studyPlan.profile().examSubjects().isEmpty()
            ? proposal.examSubjects()
            : studyPlan.profile().examSubjects();
        return "你现在要同时输出两部分内容：给用户看的分析说明，以及给系统解析的隐藏学习规划。\n"
            + "不要输出 markdown 标题、代码块。\n"
            + "第一部分是给用户看的可见内容：只写简短分析说明，解释为什么这样分阶段、为什么这样安排未来四周、当前重点科目如何分配、需要注意什么风险或节奏问题。不要直接展开完整周计划、日计划，不要复述隐藏规划明细。\n"
            + "第二部分是给系统解析的隐藏内容：必须紧跟在可见内容后面，使用标签 " + PLAN_PAYLOAD_START + " 和 " + PLAN_PAYLOAD_END + " 包裹。标签外只允许出现给用户看的分析说明。\n"
            + "标签内必须严格按以下顺序和标题输出：全局计划、建议阶段、未来几周、递进日计划。\n"
            + "标签内格式要求：\n"
            + "1. 全局计划固定 3 条，每条单独一行，以 [ ] 开头。\n"
            + "2. 建议阶段按“第1阶段·标题 / 日期范围 / 目标 / 3条 [ ] 检查点”输出。\n"
            + "3. 未来几周固定输出前4周，每周先写“第1周/第2周/第3周/第4周”，再写周目标、周重点、2-4条 [ ] 周任务。\n"
            + "4. 每周后都必须输出“递进日计划”，并依次写周一到周日；每天先写 dayLabel，再写当天 focus，再写 3-5 条 [ ] 日任务。\n"
            + "5. 如果用户问题里明确提到薄弱科目，可以适当提高该科比重，但不要把一整天几乎都安排给同一个科目；每天仍要保持科目之间的基本平衡。\n"
            + "6. 注意时间分配，除非用户明确提出特殊要求，否则单个科目在一天内占用的学习时长不要过多。\n"
            + "7. 日任务尽量具体到章节、知识点、题型、练习范围、整理动作或复盘动作；不要用空泛套话。\n"
            + "8. 只能围绕已确认科目写，不允许出现未给定科目。\n"
            + "用户本轮问题: " + nullableLabel(userMessage, "未提供") + "\n"
            + buildPlanSuggestionGenerationContext(studyPlan, proposal, allowedSubjects);
    }

    private PlanSuggestionPayload parsePlanSuggestionFromReply(
        StudyPlanService.PlanProposal proposal,
        List<String> allowedSubjects,
        String assistantReply
    ) {
        String planPayload = extractPlanPayloadBlock(assistantReply);
        if (planPayload == null || planPayload.isBlank()) {
            return null;
        }

        List<String> lines = planPayload.lines()
            .map(String::trim)
            .filter(line -> !line.isBlank())
            .map(this::stripBulletPrefix)
            .filter(line -> !line.isBlank())
            .toList();
        if (lines.isEmpty()) {
            return null;
        }

        List<String> globalPlan = extractGlobalPlanLines(lines);
        List<SuggestedPhasePayload> phases = extractPhasesFromReply(lines, proposal);
        List<SuggestedWeekPayload> weeks = extractWeeksFromReply(lines, proposal, allowedSubjects);
        if (globalPlan.isEmpty() && phases.isEmpty() && weeks.isEmpty()) {
            return null;
        }
        return new PlanSuggestionPayload(
            proposal.targetSchool(),
            proposal.targetMajor(),
            proposal.currentProgress(),
            proposal.dailyHours(),
            proposal.examDate(),
            normalizeSuggestionSubjects(allowedSubjects, proposal.examSubjects()),
            globalPlan,
            phases,
            weeks
        );
    }

    private String extractPlanPayloadBlock(String assistantReply) {
        if (assistantReply == null || assistantReply.isBlank()) {
            return null;
        }
        int startIndex = assistantReply.indexOf(PLAN_PAYLOAD_START);
        int endIndex = assistantReply.indexOf(PLAN_PAYLOAD_END);
        if (startIndex < 0 || endIndex < 0 || endIndex <= startIndex) {
            return assistantReply;
        }
        int contentStart = startIndex + PLAN_PAYLOAD_START.length();
        return assistantReply.substring(contentStart, endIndex).trim();
    }

    private String stripPlanPayloadBlock(String assistantReply) {
        if (assistantReply == null || assistantReply.isBlank()) {
            return "";
        }
        int startIndex = assistantReply.indexOf(PLAN_PAYLOAD_START);
        int endIndex = assistantReply.indexOf(PLAN_PAYLOAD_END);
        if (startIndex < 0 || endIndex < 0 || endIndex <= startIndex) {
            return assistantReply;
        }
        String before = assistantReply.substring(0, startIndex).trim();
        String after = assistantReply.substring(endIndex + PLAN_PAYLOAD_END.length()).trim();
        if (before.isBlank()) {
            return after;
        }
        if (after.isBlank()) {
            return before;
        }
        return before + "\n\n" + after;
    }

    private List<String> extractGlobalPlanLines(List<String> lines) {
        int start = findLineIndex(lines, "全局计划");
        if (start < 0) {
            return List.of();
        }
        java.util.ArrayList<String> result = new java.util.ArrayList<>();
        for (int index = start + 1; index < lines.size(); index += 1) {
            String line = lines.get(index);
            if (line.contains("建议阶段") || PHASE_TITLE_PATTERN.matcher(line).matches() || line.contains("未来几周") || WEEK_TITLE_PATTERN.matcher(line).matches()) {
                break;
            }
            if (isIgnorablePlanLine(line)) {
                continue;
            }
            if (isTaskLine(line) || looksLikeExecutablePlanLine(line)) {
                result.add(cleanTaskText(line));
            }
        }
        return result.stream().filter(this::isNonBlank).limit(5).toList();
    }

    private List<SuggestedPhasePayload> extractPhasesFromReply(List<String> lines, StudyPlanService.PlanProposal proposal) {
        java.util.ArrayList<SuggestedPhasePayload> phases = new java.util.ArrayList<>();
        for (int index = 0; index < lines.size(); index += 1) {
            String line = lines.get(index);
            if (!PHASE_TITLE_PATTERN.matcher(line).matches()) {
                continue;
            }
            String title = line;
            String startDate = "";
            String endDate = "";
            String goal = "";
            java.util.ArrayList<String> checklist = new java.util.ArrayList<>();
            for (int cursor = index + 1; cursor < lines.size(); cursor += 1) {
                String current = lines.get(cursor);
                if (PHASE_TITLE_PATTERN.matcher(current).matches() || current.contains("未来几周") || WEEK_TITLE_PATTERN.matcher(current).matches()) {
                    break;
                }
                Matcher matcher = DATE_RANGE_PATTERN.matcher(current);
                if (matcher.find()) {
                    startDate = matcher.group(1);
                    endDate = matcher.group(2);
                    continue;
                }
                if (goal.isBlank() && !isTaskLine(current)) {
                    goal = current;
                    continue;
                }
                if (isTaskLine(current) || current.length() > 4) {
                    checklist.add(cleanTaskText(current));
                }
            }
            if (!title.isBlank()) {
                phases.add(new SuggestedPhasePayload(
                    title,
                    normalizeDate(startDate, proposal.examDate()),
                    normalizeDate(endDate, proposal.examDate()),
                    goal,
                    checklist.stream().filter(this::isNonBlank).limit(3).toList()
                ));
            }
        }
        return phases;
    }

    private List<SuggestedWeekPayload> extractWeeksFromReply(
        List<String> lines,
        StudyPlanService.PlanProposal proposal,
        List<String> allowedSubjects
    ) {
        java.util.ArrayList<SuggestedWeekPayload> weeks = new java.util.ArrayList<>();
        for (int index = 0; index < lines.size(); index += 1) {
            String line = lines.get(index);
            if (!WEEK_TITLE_PATTERN.matcher(line).matches()) {
                continue;
            }
            String title = line;
            String goal = "";
            String focus = "";
            java.util.ArrayList<String> tasks = new java.util.ArrayList<>();
            java.util.ArrayList<SuggestedDayPayload> dailyPlan = new java.util.ArrayList<>();
            boolean enteredDailyPlan = false;
            for (int cursor = index + 1; cursor < lines.size(); cursor += 1) {
                String current = lines.get(cursor);
                if (WEEK_TITLE_PATTERN.matcher(current).matches()) {
                    break;
                }
                if (isWeekdayLabel(current)) {
                    enteredDailyPlan = true;
                    SuggestedDayPayload day = extractDayFromReply(lines, cursor, tasks);
                    dailyPlan.add(day);
                    continue;
                }
                if (current.contains("递进日计划")) {
                    enteredDailyPlan = true;
                    continue;
                }
                if (enteredDailyPlan) {
                    continue;
                }
                String labeledGoal = extractLabeledFieldValue(current, "goal", "周目标");
                if (isNonBlank(labeledGoal)) {
                    goal = labeledGoal;
                    continue;
                }
                String labeledFocus = extractLabeledFieldValue(current, "focus", "周重点", "当天重点");
                if (isNonBlank(labeledFocus)) {
                    focus = labeledFocus;
                    continue;
                }
                if (goal.isBlank() && !isTaskLine(current)) {
                    goal = current;
                    continue;
                }
                if (focus.isBlank() && !isTaskLine(current)) {
                    focus = current;
                    continue;
                }
                if (isIgnorablePlanLine(current)) {
                    continue;
                }
                if (isTaskLine(current) || (looksLikeSubjectTask(current) && !isLabeledFieldLine(current))) {
                    tasks.add(cleanTaskText(current));
                }
            }
            weeks.add(new SuggestedWeekPayload(title, goal, focus, tasks.stream().distinct().limit(4).toList(), dedupeDailyPlan(dailyPlan)));
        }
        return weeks;
    }

    private SuggestedDayPayload extractDayFromReply(List<String> lines, int dayLabelIndex, List<String> weekTasks) {
        String dayLabel = normalizeDayLabel(lines.get(dayLabelIndex));
        String focus = "";
        java.util.ArrayList<String> tasks = new java.util.ArrayList<>();
        for (int cursor = dayLabelIndex + 1; cursor < lines.size(); cursor += 1) {
            String current = lines.get(cursor);
            if (WEEK_TITLE_PATTERN.matcher(current).matches() || isWeekdayLabel(current)) {
                break;
            }
            if (current.contains("递进日计划")) {
                continue;
            }
            String labeledFocus = extractLabeledFieldValue(current, "focus", "当天重点", "周重点");
            if (isNonBlank(labeledFocus)) {
                focus = labeledFocus;
                continue;
            }
            if (focus.isBlank() && !isTaskLine(current)) {
                focus = current;
                continue;
            }
            if (isIgnorablePlanLine(current)) {
                continue;
            }
            if (isTaskLine(current) || (looksLikeSubjectTask(current) && !isLabeledFieldLine(current))) {
                tasks.add(cleanTaskText(current));
            }
        }
        List<String> normalizedTasks = dedupeDayTasks(tasks, weekTasks);
        return new SuggestedDayPayload(dayLabel == null ? "" : dayLabel, focus, normalizedTasks.stream().limit(5).toList());
    }

    private List<SuggestedDayPayload> dedupeDailyPlan(List<SuggestedDayPayload> days) {
        java.util.LinkedHashMap<String, SuggestedDayPayload> deduped = new java.util.LinkedHashMap<>();
        for (SuggestedDayPayload day : days) {
            if (day == null || !isNonBlank(day.dayLabel())) {
                continue;
            }
            deduped.putIfAbsent(day.dayLabel(), day);
        }
        return new java.util.ArrayList<>(deduped.values());
    }

    private boolean isWeekdayLabel(String line) {
        return normalizeDayLabel(line) != null;
    }

    private boolean isLabeledFieldLine(String line) {
        return isNonBlank(extractLabeledFieldValue(line, "goal", "focus", "dayLabel", "day label", "周目标", "周重点", "当天重点", "day"));
    }

    private boolean isTaskLine(String line) {
        return line.startsWith("[ ]") || line.startsWith("[]") || line.startsWith("-") || line.startsWith("•") || line.startsWith("1.");
    }

    private boolean looksLikeExecutablePlanLine(String line) {
        String cleaned = cleanTaskText(line);
        return !isIgnorablePlanLine(cleaned)
            && !cleaned.endsWith("：")
            && (looksLikeSubjectTask(cleaned)
                || cleaned.contains("优先")
                || cleaned.contains("推进")
                || cleaned.contains("复盘")
                || cleaned.contains("巩固")
                || cleaned.contains("整理")
                || cleaned.contains("训练")
                || cleaned.contains("回补"));
    }

    private boolean looksLikeSubjectTask(String line) {
        String cleaned = cleanTaskText(line);
        return cleaned.contains("：") || cleaned.contains("英语") || cleaned.contains("高数") || cleaned.contains("线性代数")
            || cleaned.contains("计算机网络") || cleaned.contains("计算机组成原理") || cleaned.contains("数据结构") || cleaned.contains("操作系统");
    }

    private boolean isIgnorablePlanLine(String line) {
        String cleaned = cleanTaskText(line);
        if (cleaned.isBlank()) {
            return true;
        }
        return cleaned.startsWith("#")
            || cleaned.startsWith("##")
            || cleaned.startsWith("###")
            || cleaned.matches("^[0-9]+[)）].*")
            || cleaned.contains("总体思路")
            || cleaned.matches("^第[一二三四五六七八九十]+类.*")
            || cleaned.matches("^你的.*可以分成.*类.*")
            || cleaned.matches("^(先说|下面|接下来|总体上|整体上).*");
    }

    private List<String> dedupeDayTasks(List<String> dayTasks, List<String> weekTasks) {
        java.util.ArrayList<String> filtered = new java.util.ArrayList<>();
        List<String> safeWeekTasks = weekTasks == null ? List.of() : weekTasks;
        for (String dayTask : dayTasks) {
            if (!isNonBlank(dayTask)) {
                continue;
            }
            boolean duplicatesWeekTask = safeWeekTasks.stream().anyMatch(weekTask -> sameTaskSkeleton(dayTask, weekTask));
            if (!duplicatesWeekTask && !filtered.contains(dayTask)) {
                filtered.add(dayTask);
            }
        }
        if (!filtered.isEmpty()) {
            return filtered;
        }
        return dayTasks.stream().filter(this::isNonBlank).distinct().toList();
    }

    private boolean sameTaskSkeleton(String left, String right) {
        String normalizedLeft = normalizeTaskSkeleton(left);
        String normalizedRight = normalizeTaskSkeleton(right);
        return !normalizedLeft.isBlank() && normalizedLeft.equals(normalizedRight);
    }

    private String normalizeTaskSkeleton(String value) {
        String cleaned = cleanTaskText(value)
            .replaceAll("（.*?）", "")
            .replaceAll("\\(.*?\\)", "")
            .replaceAll("围绕.*", "")
            .replaceAll("按.*", "")
            .replaceAll("明确.*", "")
            .replaceAll("并.*", "")
            .trim();
        return cleaned.replaceAll("\\s+", "");
    }

    private String cleanTaskText(String line) {
        return stripBulletPrefix(line).replaceFirst("^\\[\\s*\\]", "").trim();
    }

    private String extractLabeledFieldValue(String line, String... labels) {
        if (!isNonBlank(line) || labels == null || labels.length == 0) {
            return "";
        }
        String cleaned = cleanTaskText(line);
        for (String label : labels) {
            if (!isNonBlank(label)) {
                continue;
            }
            String quotedLabel = Pattern.quote(label.trim());
            Matcher matcher = Pattern.compile("(?i)^" + quotedLabel + "\\s*[:：]\\s*(.+)$").matcher(cleaned);
            if (matcher.matches()) {
                return matcher.group(1).trim();
            }
        }
        return "";
    }

    private String stripBulletPrefix(String line) {
        return line == null ? "" : line.replaceFirst("^(?:[-*•]+|\\d+\\.)\\s*", "").trim();
    }

    private int findLineIndex(List<String> lines, String keyword) {
        for (int index = 0; index < lines.size(); index += 1) {
            if (lines.get(index).contains(keyword)) {
                return index;
            }
        }
        return -1;
    }

    private String summarizeIntent(ChatIntentAnalysis intentAnalysis) {
        if (intentAnalysis == null) {
            return "null";
        }
        return String.format(
            Locale.ROOT,
            "candidateProfile=%s,planSuggestion=%s,reviewSummary=%s",
            intentAnalysis.candidateProfile(),
            intentAnalysis.planSuggestion(),
            intentAnalysis.reviewSummary()
        );
    }

    private String summarizeProfileHint(ProfileHintRequest profileHint) {
        if (profileHint == null) {
            return "null";
        }
        return String.format(
            Locale.ROOT,
            "targetSchool=%s,targetMajor=%s",
            profileHint.targetSchool(),
            profileHint.targetMajor()
        );
    }

    private String summarizeStructuredPayload(ChatStructuredPayloadResponse payload) {
        if (payload == null) {
            return "null";
        }

        return String.format(
            Locale.ROOT,
            "candidateProfile=%s,planSuggestion=%s,reviewSummary=%s",
            payload.candidateProfile() != null,
            payload.planSuggestion() != null,
            payload.reviewSummary() != null
        );
    }
}
