package com.frontier.kaoyan.backend.identity;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuthSessionRepository extends JpaRepository<AuthSessionEntity, String> {

    List<AuthSessionEntity> findByUserId(String userId);

    void deleteByUserId(String userId);
}
