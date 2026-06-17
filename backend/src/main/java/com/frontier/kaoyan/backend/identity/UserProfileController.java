package com.frontier.kaoyan.backend.identity;

import com.frontier.kaoyan.backend.common.api.ApiResponse;
import com.frontier.kaoyan.backend.identity.api.AuthUserResponse;
import com.frontier.kaoyan.backend.identity.api.UpdateUserProfileRequest;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/users/profile")
public class UserProfileController {

    private final AuthService authService;
    private final DemoIdentityService identityService;

    public UserProfileController(AuthService authService, DemoIdentityService identityService) {
        this.authService = authService;
        this.identityService = identityService;
    }

    @GetMapping
    public ApiResponse<AuthUserResponse> getProfile() {
        return ApiResponse.success(authService.getCurrentUser(identityService.currentUserId()));
    }

    @PutMapping
    public ApiResponse<Map<String, AuthUserResponse>> updateProfile(@Valid @RequestBody UpdateUserProfileRequest request) {
        return ApiResponse.success(Map.of("profile", authService.updateProfile(identityService.currentUserId(), request)));
    }
}
