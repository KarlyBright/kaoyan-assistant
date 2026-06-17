package com.frontier.kaoyan.backend.studyplan;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudyMilestoneRepository extends JpaRepository<StudyMilestoneEntity, String> {

    List<StudyMilestoneEntity> findByUserId(String userId);

    void deleteByUserIdAndSourceType(String userId, String sourceType);

    Optional<StudyMilestoneEntity> findByIdAndUserId(String id, String userId);
}
