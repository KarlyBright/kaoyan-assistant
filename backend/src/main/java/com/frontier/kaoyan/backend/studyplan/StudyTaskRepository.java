package com.frontier.kaoyan.backend.studyplan;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudyTaskRepository extends JpaRepository<StudyTaskEntity, String> {

    List<StudyTaskEntity> findByUserId(String userId);

    List<StudyTaskEntity> findByPlanIdOrderByDateAscSortOrderAscCreatedAtAsc(String planId);

    List<StudyTaskEntity> findByWeekIdOrderByDateAscSortOrderAscCreatedAtAsc(String weekId);

    List<StudyTaskEntity> findByUserIdAndSourceType(String userId, String sourceType);

    Optional<StudyTaskEntity> findByIdAndUserId(String id, String userId);

    void deleteByUserIdAndSourceType(String userId, String sourceType);
}
