package com.frontier.kaoyan.backend.studyplan.api;

public record MilestoneResponse(
    String id,
    String title,
    String description,
    String deadline,
    int progress,
    int subtaskTotal,
    int subtaskDone,
    String sourceType
) {
}
