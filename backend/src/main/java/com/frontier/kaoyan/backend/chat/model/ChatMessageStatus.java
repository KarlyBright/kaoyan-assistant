package com.frontier.kaoyan.backend.chat.model;

public enum ChatMessageStatus {
    PENDING,
    COMPLETED,
    FAILED;

    public String toApiValue() {
        return name().toLowerCase();
    }
}
