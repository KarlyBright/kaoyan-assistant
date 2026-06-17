package com.frontier.kaoyan.backend.studyplan.api;

public record TaskResponse(
    String id,
    String title,
    boolean completed,
    String date,
    Integer duration,
    String priority,
    String sourceType,
    String planId,
    String phaseId,
    String weekId,
    String subject,
    String taskType,
    Integer sortOrder
) {
}
