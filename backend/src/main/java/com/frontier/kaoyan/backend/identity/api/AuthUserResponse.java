package com.frontier.kaoyan.backend.identity.api;

import java.util.List;

public record AuthUserResponse(
    String id,
    String username,
    String nickname,
    String avatar,
    String signature,
    String status,
    String targetSchool,
    String targetMajor,
    List<String> examSubjects
) {
}
