package com.frontier.kaoyan.backend.checkin;

import com.frontier.kaoyan.backend.checkin.api.CheckInResponse;
import com.frontier.kaoyan.backend.common.support.ClockProvider;
import com.frontier.kaoyan.backend.common.support.IdGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CheckInService {

    private final CheckInRepository checkInRepository;
    private final IdGenerator idGenerator;
    private final ClockProvider clockProvider;

    public CheckInService(CheckInRepository checkInRepository, IdGenerator idGenerator, ClockProvider clockProvider) {
        this.checkInRepository = checkInRepository;
        this.idGenerator = idGenerator;
        this.clockProvider = clockProvider;
    }

    @Transactional
    public CheckInResponse createCheckIn(String userId, String date) {
        long now = clockProvider.now();
        CheckInEntity entity = checkInRepository.findByUserIdAndDate(userId, date)
            .orElseGet(() -> {
                CheckInEntity created = new CheckInEntity();
                created.setId(idGenerator.nextId());
                created.setUserId(userId);
                created.setDate(date);
                created.setCreatedAt(now);
                return created;
            });
        entity.setChecked(true);
        entity.setUpdatedAt(now);
        checkInRepository.save(entity);
        return new CheckInResponse(entity.getDate(), entity.isChecked());
    }
}
