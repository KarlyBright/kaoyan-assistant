package com.frontier.kaoyan.backend.chat;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatMessageRepository extends JpaRepository<ChatMessageEntity, String> {

    List<ChatMessageEntity> findBySessionIdAndUserIdOrderByTimestampAsc(String sessionId, String userId);

    void deleteBySessionIdAndUserId(String sessionId, String userId);
}
