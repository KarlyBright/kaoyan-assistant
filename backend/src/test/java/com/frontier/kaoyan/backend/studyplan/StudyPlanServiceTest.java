package com.frontier.kaoyan.backend.studyplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.frontier.kaoyan.backend.common.api.ApiException;
import com.frontier.kaoyan.backend.common.support.ClockProvider;
import com.frontier.kaoyan.backend.common.support.IdGenerator;
import com.frontier.kaoyan.backend.studyplan.api.MilestoneResponse;
import com.frontier.kaoyan.backend.studyplan.api.StudyMilestoneRequest;
import com.frontier.kaoyan.backend.studyplan.api.StudyPlanPhaseRequest;
import com.frontier.kaoyan.backend.studyplan.api.StudyTaskRequest;
import com.frontier.kaoyan.backend.studyplan.api.TaskResponse;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StudyPlanServiceTest {

    @Mock
    private StudyTaskRepository studyTaskRepository;

    @Mock
    private StudyWeeklyPlanRepository studyWeeklyPlanRepository;

    @Mock
    private StudyPlanRepository studyPlanRepository;

    @Mock
    private StudyPlanPhaseRepository studyPlanPhaseRepository;

    @Mock
    private StudyPlanMapper studyPlanMapper;

    @Mock
    private IdGenerator idGenerator;

    @Mock
    private ClockProvider clockProvider;

    @InjectMocks
    private StudyPlanService studyPlanService;

    @Test
    void createTaskPersistsAndReturnsMappedPayload() {
        when(idGenerator.nextId()).thenReturn("task-1");
        when(clockProvider.now()).thenReturn(10L);
        when(studyPlanRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc("demo-user", StudyPlanStatus.ACTIVE)).thenReturn(Optional.of(activePlan()));
        TaskResponse expected = new TaskResponse("task-1", "Algorithms", false, "2026-04-17", 90, null, StudyPlanSource.MANUAL, "plan-1", "phase-1", "week-1", "英语", StudyTaskType.PRACTICE, 80);
        when(studyPlanMapper.toTaskResponse(org.mockito.ArgumentMatchers.any(StudyTaskEntity.class))).thenReturn(expected);
        when(studyWeeklyPlanRepository.findByPlanIdOrderByWeekIndexAscCreatedAtAsc("plan-1")).thenReturn(List.of(activeWeek()));

        TaskResponse response = studyPlanService.createTask(
            "demo-user",
            new StudyTaskRequest("Algorithms", false, "2026-04-17", 90, null)
        );

        assertThat(response.id()).isEqualTo("task-1");
        assertThat(response.title()).isEqualTo("Algorithms");
        verify(studyTaskRepository).save(org.mockito.ArgumentMatchers.any(StudyTaskEntity.class));
    }

    @Test
    void createMilestoneRejectsDoneCountAboveTotal() {
        assertThatThrownBy(() -> studyPlanService.createMilestone(
            "demo-user",
            new StudyMilestoneRequest("Milestone", "desc", "2026-05-01", 50, 2, 3)
        )).isInstanceOf(ApiException.class)
            .hasMessage("subtaskDone: must be less than or equal to subtaskTotal");
    }

    @Test
    void createPhasePersistsManualStage() {
        when(clockProvider.now()).thenReturn(20L);
        when(idGenerator.nextId()).thenReturn("phase-2");
        when(studyPlanRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc("demo-user", StudyPlanStatus.ACTIVE)).thenReturn(Optional.of(activePlan()));
        when(studyPlanPhaseRepository.findByPlanIdOrderBySortOrderAscCreatedAtAsc("plan-1")).thenReturn(List.of(existingPhase()));

        studyPlanService.createPhase(
            "demo-user",
            new StudyPlanPhaseRequest("Sprint Stage", "2026-04-21", "2026-05-20", "Push practice volume", "Finish the weekly question targets", 35)
        );

        verify(studyPlanPhaseRepository).save(any(StudyPlanPhaseEntity.class));
    }

    @Test
    void deletePhaseDetachesRelatedWeeksAndTasks() {
        StudyPlanPhaseEntity phase = existingPhase();
        StudyTaskEntity task = new StudyTaskEntity();
        task.setId("task-2");
        task.setPlanId("plan-1");
        task.setPhaseId("phase-1");
        task.setUpdatedAt(1L);

        StudyWeeklyPlanEntity week = activeWeek();
        week.setPlanId("plan-1");
        week.setPhaseId("phase-1");
        when(clockProvider.now()).thenReturn(30L, 31L, 32L, 33L);
        when(studyPlanPhaseRepository.findById("phase-1")).thenReturn(Optional.of(phase));
        when(studyPlanRepository.findById("plan-1")).thenReturn(Optional.of(activePlan()));
        when(studyTaskRepository.findByPlanIdOrderByDateAscSortOrderAscCreatedAtAsc("plan-1")).thenReturn(List.of(task));
        when(studyWeeklyPlanRepository.findByPlanIdOrderByWeekIndexAscCreatedAtAsc("plan-1")).thenReturn(List.of(week));
        when(studyPlanPhaseRepository.findByPlanIdOrderBySortOrderAscCreatedAtAsc("plan-1")).thenReturn(List.of());

        studyPlanService.deletePhase("demo-user", "phase-1");

        assertThat(task.getPhaseId()).isNull();
        assertThat(week.getPhaseId()).isNull();
        verify(studyTaskRepository).save(task);
        verify(studyWeeklyPlanRepository, org.mockito.Mockito.atLeastOnce()).save(week);
        verify(studyPlanPhaseRepository).delete(phase);
    }

    @Test
    void buildPlanProposalUsesDefaultSubjectsAndHoursForPlanningConversation() {
        Optional<StudyPlanService.PlanProposal> proposal = studyPlanService.buildPlanProposal(
            "demo-user",
            "请帮我做一个南京大学计算机专业的考研学习规划，我想知道接下来怎么复习"
        );

        assertThat(proposal).isPresent();
        assertThat(proposal.orElseThrow().targetSchool()).isEqualTo("南京大学");
        assertThat(proposal.orElseThrow().targetMajor()).contains("计算机");
        assertThat(proposal.orElseThrow().examSubjects()).containsExactly("英语", "政治", "专业课");
        assertThat(proposal.orElseThrow().dailyHours()).isEqualTo(4);
    }

    @Test
    void buildPlanProposalInfersSubjectsFromMessageWhenAvailable() {
        Optional<StudyPlanService.PlanProposal> proposal = studyPlanService.buildPlanProposal(
            "demo-user",
            "我想报考清华大学计算机专业，英语和408比较弱，帮我规划后面的复习安排"
        );

        assertThat(proposal).isPresent();
        assertThat(proposal.orElseThrow().examSubjects()).containsExactly("英语", "408");
    }

    private StudyPlanEntity activePlan() {
        StudyPlanEntity entity = new StudyPlanEntity();
        entity.setId("plan-1");
        entity.setUserId("demo-user");
        entity.setExamSubjectsText("英语|数学");
        entity.setStatus(StudyPlanStatus.ACTIVE);
        return entity;
    }

    private StudyWeeklyPlanEntity activeWeek() {
        StudyWeeklyPlanEntity entity = new StudyWeeklyPlanEntity();
        entity.setId("week-1");
        entity.setUserId("demo-user");
        entity.setPlanId("plan-1");
        entity.setPhaseId("phase-1");
        entity.setStartDate("2026-04-14");
        entity.setEndDate("2026-04-20");
        entity.setWeekIndex(1);
        entity.setStatus(StudyWeekStatus.NOT_STARTED);
        entity.setGoal("goal");
        entity.setFocus("focus");
        entity.setSummary("summary");
        entity.setFocusSubjectsText("英语|数学");
        entity.setSubjectDistributionText("英语50% | 数学50%");
        return entity;
    }

    private StudyPlanPhaseEntity existingPhase() {
        StudyPlanPhaseEntity entity = new StudyPlanPhaseEntity();
        entity.setId("phase-1");
        entity.setPlanId("plan-1");
        entity.setName("Existing phase");
        entity.setStartDate("2026-04-14");
        entity.setEndDate("2026-05-14");
        entity.setGoal("Solidify the basics");
        entity.setCompletionCriteria("Finish core exercises");
        entity.setSortOrder(1);
        entity.setProgress(10);
        entity.setSourceType(StudyPlanSource.MANUAL);
        return entity;
    }
}
