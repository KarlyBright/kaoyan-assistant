package com.frontier.kaoyan.backend.chat.model;

public enum ChatRole {
    USER,
    ASSISTANT;

    public String toApiValue() {
        return name().toLowerCase();
    }
}
