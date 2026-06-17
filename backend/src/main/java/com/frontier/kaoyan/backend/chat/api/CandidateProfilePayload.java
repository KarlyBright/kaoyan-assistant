package com.frontier.kaoyan.backend.chat.api;

import java.util.List;

public record CandidateProfilePayload(
    String targetSchool,
    String targetMajor,
    List<String> examSubjects
) {
}
