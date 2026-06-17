package com.frontier.kaoyan.backend.studyplan.api;

import java.util.List;

public record StudyPlanResponse(
    StudyPlanMetaResponse plan,
    List<PhaseResponse> phases,
    List<TaskResponse> tasks,
    List<MilestoneResponse> milestones,
    List<WeeklyPlanResponse> weeklyPlans,
    StudyPlanProfileResponse profile
) {
}
