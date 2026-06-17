package com.frontier.kaoyan.backend.studyplan;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudyPlanPhaseRepository extends JpaRepository<StudyPlanPhaseEntity, String> {

    List<StudyPlanPhaseEntity> findByPlanIdOrderBySortOrderAscCreatedAtAsc(String planId);

    Optional<StudyPlanPhaseEntity> findByIdAndPlanId(String id, String planId);
}
