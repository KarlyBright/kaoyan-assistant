package com.frontier.kaoyan.backend.chat;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatSessionRepository extends JpaRepository<ChatSessionEntity, String> {

    List<ChatSessionEntity> findByUserIdAndSceneTypeOrderByUpdatedAtDesc(String userId, String sceneType);

    Optional<ChatSessionEntity> findByIdAndUserIdAndSceneType(String id, String userId, String sceneType);
}
