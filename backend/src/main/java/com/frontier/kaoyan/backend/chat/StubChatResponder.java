package com.frontier.kaoyan.backend.chat;

import com.frontier.kaoyan.backend.chat.api.PlanSuggestionPayload;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "app.ai", name = "enabled", havingValue = "false", matchIfMissing = true)
public class StubChatResponder implements ChatResponder {

    @Override
    public ChatIntentAnalysis analyzeIntent(IntentRequest request) {
        String latestUserMessage = request.messages().stream()
            .filter(message -> "user".equals(message.role()))
            .reduce((first, second) -> second)
            .map(ChatResponder.ConversationMessage::content)
            .orElse("");
        String normalized = latestUserMessage == null ? "" : latestUserMessage.trim().toLowerCase();

        boolean candidateProfile = normalized.contains("目标院校")
            || normalized.contains("目标专业")
            || latestUserMessage.contains("学校")
            || latestUserMessage.contains("专业")
            || latestUserMessage.contains("报考")
            || normalized.contains("school")
            || normalized.contains("major");
        boolean planSuggestion = latestUserMessage.contains("计划")
            || latestUserMessage.contains("规划")
            || latestUserMessage.contains("安排")
            || latestUserMessage.contains("怎么学")
            || normalized.contains("plan")
            || normalized.contains("schedule");
        boolean reviewSummary = latestUserMessage.contains("复盘")
            || latestUserMessage.contains("总结")
            || latestUserMessage.contains("回顾")
            || (latestUserMessage.contains("今天") && (latestUserMessage.contains("完成") || latestUserMessage.contains("做了") || latestUserMessage.contains("背了")));

        return new ChatIntentAnalysis(candidateProfile, planSuggestion, reviewSummary);
    }

    @Override
    public String analyzeMood(String message) {
        String normalized = message == null ? "" : message.trim().toLowerCase();
        if (normalized.matches(".*(不开心|不高兴|难过|伤心|失落|低落|沮丧|郁闷|委屈|sad|down|upset|unhappy|depressed|frustrated|disappointed).*")) {
            return "stressed";
        }
        if (normalized.matches(".*(焦虑|担心|害怕|紧张|anxious|worried|nervous|afraid).*")) {
            return "anxious";
        }
        if (normalized.matches(".*(压力|崩溃|累|疲惫|stress|stressed|overwhelmed|exhausted|burnt).*")) {
            return "stressed";
        }
        if (normalized.matches(".*(困惑|迷茫|不知道|纠结|confused|lost|uncertain|unsure).*")) {
            return "confused";
        }
        if (normalized.matches(".*(开心|高兴|满意|轻松|快乐|有希望|happy|great|good|proud|relieved|calm).*")) {
            return "happy";
        }
        return "neutral";
    }

    @Override
    public PlanSuggestionPayload generatePlanSuggestion(PlanSuggestionRequest request) {
        return null;
    }

    @Override
    public void streamReply(ChatRequest request, java.util.function.Consumer<String> onChunk) {
        String latestUserMessage = request.messages().stream()
            .filter(message -> "user".equals(message.role()))
            .reduce((first, second) -> second)
            .map(ChatResponder.ConversationMessage::content)
            .orElse("");

        for (String chunk : streamChunks(latestUserMessage)) {
            onChunk.accept(chunk);
        }
    }

    public List<String> streamChunks(String userMessage) {
        String response = buildResponse(userMessage == null ? "" : userMessage.trim());
        return chunk(response, 12);
    }

    private String buildResponse(String userMessage) {
        String lower = userMessage.toLowerCase();
        if (userMessage.contains("目标院校") && userMessage.contains("目标专业") && userMessage.contains("科目")) {
            return "## 学习规划建议\n\n我会先按学习规划页的结构给你建议：先看全局计划，再看未来几周重点。聊天页只提供建议，不会替你直接改计划。\n\n你可以继续补充每天时长、薄弱科目、座右铭或学习备注，我会把建议收得更贴近你的真实节奏。\n";
        }
        if (userMessage.contains("单词") || userMessage.contains("阅读") || userMessage.contains("每天") && userMessage.contains("英语")) {
            return "## 已更新建议节奏\n\n我会把你补充的英语任务量纳入建议里，让全局计划和未来几周安排保持一致。\n\n如果还想继续调整，比如提高专业课权重、降低每日时长，直接继续补充，我会继续细化建议。\n";
        }
        if (userMessage.contains("复盘") || userMessage.contains("今天") && (userMessage.contains("完成") || userMessage.contains("背了") || userMessage.contains("做了"))) {
            return "## 今日复盘\n\n我会结合学习规划页里的真实任务数据，从执行度、节奏质量、重点覆盖度三个角度帮你看今天的状态。\n\n重点不是替你改计划，而是帮你看清哪里推进得好、哪里偏了，以及明天该怎么调。\n";
        }
        if (lower.contains("school") || userMessage.contains("学校") || userMessage.contains("择校")) {
            return "## 院校推荐\n\n我会按冲刺、稳妥、保底三档给你推荐，但不会只给学校名单，而是一起考虑专业匹配、考试科目是否一致、你每天可投入时长、学习备注、地区偏好和复习成本。\n\n输出时每所学校都会说明：为什么适合、主要风险是什么、适合什么样的考生。\n\n如果你还没补充本科背景、是否跨考、目标城市、最强科目和风险偏好，我会先做保守推荐，并把信息缺口单独列出来。\n";
        }
        if (lower.contains("plan") || userMessage.contains("计划") || userMessage.contains("安排")) {
            return "## Study Plan Suggestion\n\nStart from a stable global plan, then only arrange the next few weeks in detail. Keep each day limited to a few essential tasks so the plan stays executable instead of looking complete only on paper.\n";
        }
        if (lower.contains("english") || userMessage.contains("英语")) {
            return "## English Preparation\n\nFocus on repeated exposure instead of cramming. Build a light but daily routine for vocabulary, one reading passage, and a short review. Track mistakes by type so the next session starts from weak points instead of random practice.\n";
        }
        return "Thanks for the message. This local backend is using a deterministic assistant so frontend development works without an external model. Ask about schools, study plans, or exam prep and I will respond with stable streamed markdown that the UI can render and test against.\n";
    }

    private List<String> chunk(String text, int chunkSize) {
        List<String> chunks = new ArrayList<>();
        for (int i = 0; i < text.length(); i += chunkSize) {
            chunks.add(text.substring(i, Math.min(text.length(), i + chunkSize)));
        }
        return chunks;
    }
}
