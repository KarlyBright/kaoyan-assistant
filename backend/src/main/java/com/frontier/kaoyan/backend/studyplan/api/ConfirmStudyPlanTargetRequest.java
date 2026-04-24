package com.frontier.kaoyan.backend.studyplan.api;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

public record ConfirmStudyPlanTargetRequest(
    @NotBlank String targetSchool,
    @NotBlank String targetMajor,
    List<String> examSubjects
) {
}
