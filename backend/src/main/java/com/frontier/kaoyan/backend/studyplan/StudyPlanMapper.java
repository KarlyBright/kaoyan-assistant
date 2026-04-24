package com.frontier.kaoyan.backend.studyplan;

import com.frontier.kaoyan.backend.studyplan.api.MilestoneResponse;
import com.frontier.kaoyan.backend.studyplan.api.PhaseResponse;
import com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse;
import com.frontier.kaoyan.backend.studyplan.api.TaskResponse;
import com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanDayResponse;
import com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanResponse;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class StudyPlanMapper {

    public TaskResponse toTaskResponse(StudyTaskEntity entity) {
        return new TaskResponse(
            entity.getId(),
            entity.getTitle(),
            entity.isCompleted(),
            entity.getDate(),
            entity.getDuration(),
            entity.getPriority(),
            entity.getSourceType(),
            entity.getPlanId(),
            entity.getPhaseId(),
            entity.getWeekId(),
            entity.getSubject(),
            entity.getTaskType(),
            entity.getSortOrder()
        );
    }

    public PhaseResponse toPhaseResponse(StudyPlanPhaseEntity entity) {
        return new PhaseResponse(
            entity.getId(),
            entity.getName(),
            entity.getStartDate(),
            entity.getEndDate(),
            entity.getGoal(),
            entity.getCompletionCriteria(),
            entity.getSortOrder(),
            entity.getProgress(),
            entity.getSourceType()
        );
    }

    public MilestoneResponse toMilestoneResponse(StudyMilestoneEntity entity) {
        return new MilestoneResponse(
            entity.getId(),
            entity.getTitle(),
            entity.getDescription(),
            entity.getDeadline(),
            entity.getProgress(),
            entity.getSubtaskTotal(),
            entity.getSubtaskDone(),
            entity.getSourceType()
        );
    }

    public WeeklyPlanResponse toWeeklyPlanResponse(StudyWeeklyPlanEntity entity, List<WeeklyPlanDayResponse> dailyPlan) {
        return new WeeklyPlanResponse(
            entity.getId(),
            entity.getPhaseId(),
            entity.getWeekIndex(),
            entity.getWeekLabel(),
            entity.getStartDate(),
            entity.getEndDate(),
            entity.getGoal(),
            entity.getFocus(),
            entity.getSummary(),
            splitSubjects(entity.getFocusSubjectsText()),
            entity.getSubjectDistributionText(),
            entity.getProgress(),
            entity.getStatus(),
            dailyPlan
        );
    }

    public StudyPlanProfileResponse toProfileResponse(StudyPlanEntity entity) {
        return new StudyPlanProfileResponse(
            entity.getId(),
            entity.getVersion(),
            entity.getStatus(),
            entity.getTargetSchool(),
            entity.getTargetMajor(),
            splitSubjects(entity.getExamSubjectsText()),
            entity.getDailyHours(),
            entity.getCurrentProgress(),
            entity.getExamDate(),
            entity.getConfirmedAt(),
            entity.getUpdatedAt()
        );
    }

    private List<String> splitSubjects(String examSubjectsText) {
        if (examSubjectsText == null || examSubjectsText.isBlank()) {
            return List.of();
        }
        return Arrays.stream(examSubjectsText.split("\\|"))
            .map(String::trim)
            .filter(value -> !value.isBlank())
            .toList();
    }
}
