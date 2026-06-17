package com.frontier.kaoyan.backend.studyplan;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudyPlanProfileRepository extends JpaRepository<StudyPlanProfileEntity, String> {

    Optional<StudyPlanProfileEntity> findByUserId(String userId);
}
