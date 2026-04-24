package com.frontier.kaoyan.backend.identity.api;

public record AuthResponse(String token, AuthUserResponse user) {
}
