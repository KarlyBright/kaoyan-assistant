package com.frontier.kaoyan.backend.checkin;

import com.frontier.kaoyan.backend.checkin.api.CheckInRequest;
import com.frontier.kaoyan.backend.checkin.api.CheckInResponse;
import com.frontier.kaoyan.backend.common.api.ApiResponse;
import com.frontier.kaoyan.backend.identity.DemoIdentityService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/check-ins")
public class CheckInController {

    private final CheckInService checkInService;
    private final DemoIdentityService demoIdentityService;

    public CheckInController(CheckInService checkInService, DemoIdentityService demoIdentityService) {
        this.checkInService = checkInService;
        this.demoIdentityService = demoIdentityService;
    }

    @PostMapping
    public ApiResponse<CheckInResponse> createCheckIn(@Valid @RequestBody CheckInRequest request) {
        return ApiResponse.success(checkInService.createCheckIn(demoIdentityService.currentUserId(), request.date()));
    }
}
