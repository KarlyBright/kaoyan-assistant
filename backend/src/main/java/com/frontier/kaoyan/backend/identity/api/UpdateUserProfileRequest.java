package com.frontier.kaoyan.backend.identity.api;

import java.util.List;

public record UpdateUserProfileRequest(
    String nickname,
    String avatar,
    String signature,
    String status,
    String targetSchool,
    String targetMajor,
    List<String> examSubjects
) {
}
