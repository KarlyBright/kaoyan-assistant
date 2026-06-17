package com.frontier.kaoyan.backend.studyplan.api;

import java.util.List;

public record StudyPlanProfileResponse(
    String planId,
    int planVersion,
    String planStatus,
    String targetSchool,
    String targetMajor,
    List<String> examSubjects,
    int dailyHours,
    String currentProgress,
    String examDate,
    long confirmedAt,
    long updatedAt
) {
}
