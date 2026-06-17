package com.frontier.kaoyan.backend.studyplan;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudyPlanRepository extends JpaRepository<StudyPlanEntity, String> {

    Optional<StudyPlanEntity> findFirstByUserIdAndStatusOrderByCreatedAtDesc(String userId, String status);

    List<StudyPlanEntity> findByUserIdAndStatusOrderByCreatedAtDesc(String userId, String status);

    List<StudyPlanEntity> findByUserIdOrderByCreatedAtDesc(String userId);
}
