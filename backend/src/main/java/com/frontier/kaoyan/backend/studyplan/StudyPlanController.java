package com.frontier.kaoyan.backend.studyplan;

import com.frontier.kaoyan.backend.common.api.ApiResponse;
import com.frontier.kaoyan.backend.identity.DemoIdentityService;
import com.frontier.kaoyan.backend.studyplan.api.MilestoneResponse;
import com.frontier.kaoyan.backend.studyplan.api.PhaseResponse;
import com.frontier.kaoyan.backend.studyplan.api.ConfirmStudyPlanTargetRequest;
import com.frontier.kaoyan.backend.studyplan.api.ImportPlanSuggestionRequest;
import com.frontier.kaoyan.backend.studyplan.api.StudyMilestoneRequest;
import com.frontier.kaoyan.backend.studyplan.api.StudyPlanPhaseRequest;
import com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileRequest;
import com.frontier.kaoyan.backend.studyplan.api.StudyPlanResponse;
import com.frontier.kaoyan.backend.studyplan.api.StudyTaskRequest;
import com.frontier.kaoyan.backend.studyplan.api.StudyWeeklyPlanRequest;
import com.frontier.kaoyan.backend.studyplan.api.TaskResponse;
import com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/study-plan")
public class StudyPlanController {

    private final StudyPlanService studyPlanService;
    private final DemoIdentityService demoIdentityService;

    public StudyPlanController(StudyPlanService studyPlanService, DemoIdentityService demoIdentityService) {
        this.studyPlanService = studyPlanService;
        this.demoIdentityService = demoIdentityService;
    }

    @GetMapping
    public ApiResponse<StudyPlanResponse> getStudyPlan() {
        return ApiResponse.success(studyPlanService.getStudyPlan(demoIdentityService.currentUserId()));
    }

    @PutMapping("/profile")
    public ApiResponse<StudyPlanResponse> updateStudyPlanProfile(@Valid @RequestBody StudyPlanProfileRequest request) {
        return ApiResponse.success(studyPlanService.updateStudyPlanProfile(demoIdentityService.currentUserId(), request));
    }

    @PatchMapping("/profile/target")
    public ApiResponse<StudyPlanResponse> confirmStudyPlanTarget(@Valid @RequestBody ConfirmStudyPlanTargetRequest request) {
        return ApiResponse.success(studyPlanService.confirmStudyPlanTarget(
            demoIdentityService.currentUserId(),
            request.targetSchool(),
            request.targetMajor(),
            request.examSubjects()
        ));
    }

    @PostMapping("/import-suggestion")
    public ApiResponse<StudyPlanResponse> importPlanSuggestion(@Valid @RequestBody ImportPlanSuggestionRequest request) {
        return ApiResponse.success(studyPlanService.importPlanSuggestion(demoIdentityService.currentUserId(), request));
    }

    @PostMapping("/tasks")
    public ApiResponse<TaskResponse> createTask(@Valid @RequestBody StudyTaskRequest request) {
        return ApiResponse.success(studyPlanService.createTask(demoIdentityService.currentUserId(), request));
    }

    @PostMapping("/phases")
    public ApiResponse<PhaseResponse> createPhase(@Valid @RequestBody StudyPlanPhaseRequest request) {
        return ApiResponse.success(studyPlanService.createPhase(demoIdentityService.currentUserId(), request));
    }

    @PatchMapping("/phases/{phaseId}")
    public ApiResponse<PhaseResponse> updatePhase(@PathVariable String phaseId, @Valid @RequestBody StudyPlanPhaseRequest request) {
        return ApiResponse.success(studyPlanService.updatePhase(demoIdentityService.currentUserId(), phaseId, request));
    }

    @DeleteMapping("/phases/{phaseId}")
    public ApiResponse<Void> deletePhase(@PathVariable String phaseId) {
        studyPlanService.deletePhase(demoIdentityService.currentUserId(), phaseId);
        return ApiResponse.successWithoutData();
    }

    @PostMapping("/weeks")
    public ApiResponse<WeeklyPlanResponse> createWeeklyPlan(@Valid @RequestBody StudyWeeklyPlanRequest request) {
        return ApiResponse.success(studyPlanService.createWeeklyPlan(demoIdentityService.currentUserId(), request));
    }

    @PatchMapping("/weeks/{weekId}")
    public ApiResponse<WeeklyPlanResponse> updateWeeklyPlan(
        @PathVariable String weekId,
        @Valid @RequestBody StudyWeeklyPlanRequest request
    ) {
        return ApiResponse.success(studyPlanService.updateWeeklyPlan(demoIdentityService.currentUserId(), weekId, request));
    }

    @PatchMapping("/tasks/{taskId}")
    public ApiResponse<TaskResponse> updateTask(@PathVariable String taskId, @Valid @RequestBody StudyTaskRequest request) {
        return ApiResponse.success(studyPlanService.updateTask(demoIdentityService.currentUserId(), taskId, request));
    }

    @DeleteMapping("/tasks/{taskId}")
    public ApiResponse<Void> deleteTask(@PathVariable String taskId) {
        studyPlanService.deleteTask(demoIdentityService.currentUserId(), taskId);
        return ApiResponse.successWithoutData();
    }

    @PostMapping("/milestones")
    public ApiResponse<MilestoneResponse> createMilestone(@Valid @RequestBody StudyMilestoneRequest request) {
        return ApiResponse.success(studyPlanService.createMilestone(demoIdentityService.currentUserId(), request));
    }

    @PatchMapping("/milestones/{milestoneId}")
    public ApiResponse<MilestoneResponse> updateMilestone(
        @PathVariable String milestoneId,
        @Valid @RequestBody StudyMilestoneRequest request
    ) {
        return ApiResponse.success(studyPlanService.updateMilestone(demoIdentityService.currentUserId(), milestoneId, request));
    }

    @DeleteMapping("/milestones/{milestoneId}")
    public ApiResponse<Void> deleteMilestone(@PathVariable String milestoneId) {
        studyPlanService.deleteMilestone(demoIdentityService.currentUserId(), milestoneId);
        return ApiResponse.successWithoutData();
    }

    @DeleteMapping("/reset")
    public ApiResponse<Void> resetStudyPlan() {
        studyPlanService.resetStudyPlan(demoIdentityService.currentUserId());
        return ApiResponse.successWithoutData();
    }
}
