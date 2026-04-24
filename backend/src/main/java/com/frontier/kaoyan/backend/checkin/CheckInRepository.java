package com.frontier.kaoyan.backend.checkin;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CheckInRepository extends JpaRepository<CheckInEntity, String> {

    Optional<CheckInEntity> findByUserIdAndDate(String userId, String date);
}
