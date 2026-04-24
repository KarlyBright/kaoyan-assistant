package com.frontier.kaoyan.backend.identity;

public record AuthenticatedUser(String userId, String token) {
}
