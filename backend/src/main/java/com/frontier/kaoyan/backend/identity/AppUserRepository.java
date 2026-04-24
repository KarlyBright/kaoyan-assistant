package com.frontier.kaoyan.backend.identity;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<AppUserEntity, String> {

    boolean existsByUsername(String username);

    Optional<AppUserEntity> findByUsername(String username);
}
