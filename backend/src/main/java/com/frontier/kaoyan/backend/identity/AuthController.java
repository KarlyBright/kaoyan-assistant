package com.frontier.kaoyan.backend.identity;

import com.frontier.kaoyan.backend.common.api.ApiResponse;
import com.frontier.kaoyan.backend.identity.api.AuthResponse;
import com.frontier.kaoyan.backend.identity.api.AuthUserResponse;
import com.frontier.kaoyan.backend.identity.api.LoginRequest;
import com.frontier.kaoyan.backend.identity.api.RegisterRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;
    private final DemoIdentityService identityService;

    public AuthController(AuthService authService, DemoIdentityService identityService) {
        this.authService = authService;
        this.identityService = identityService;
    }

    @PostMapping("/register")
    public ApiResponse<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ApiResponse.success(authService.register(request));
    }

    @PostMapping("/login")
    public ApiResponse<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ApiResponse.success(authService.login(request));
    }

    @GetMapping("/me")
    public ApiResponse<AuthUserResponse> me() {
        return ApiResponse.success(authService.getCurrentUser(identityService.currentUserId()));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(@RequestHeader(name = "Authorization", required = false) String authorization) {
        if (authorization != null && authorization.startsWith("Bearer ")) {
            authService.logout(authorization.substring("Bearer ".length()).trim());
        }
        return ApiResponse.success(null);
    }
}
