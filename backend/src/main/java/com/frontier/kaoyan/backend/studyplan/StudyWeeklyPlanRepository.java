package com.frontier.kaoyan.backend.studyplan;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudyWeeklyPlanRepository extends JpaRepository<StudyWeeklyPlanEntity, String> {

    List<StudyWeeklyPlanEntity> findByUserIdOrderByStartDateAscCreatedAtAsc(String userId);

    List<StudyWeeklyPlanEntity> findByPlanIdOrderByWeekIndexAscCreatedAtAsc(String planId);

    List<StudyWeeklyPlanEntity> findByPlanIdAndPhaseIdInOrderByWeekIndexAscCreatedAtAsc(String planId, List<String> phaseIds);

    void deleteByUserId(String userId);
}
