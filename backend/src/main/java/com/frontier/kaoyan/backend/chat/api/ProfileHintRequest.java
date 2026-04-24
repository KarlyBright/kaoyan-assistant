package com.frontier.kaoyan.backend.chat.api;

public record ProfileHintRequest(
    String targetSchool,
    String targetMajor
) {
}
