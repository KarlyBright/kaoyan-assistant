package com.frontier.kaoyan.backend.chat;

public final class ChatScene {

    public static final String GENERAL = "general";
    public static final String MOOD = "mood";

    private ChatScene() {
    }

    public static String normalize(String scene) {
        if (MOOD.equalsIgnoreCase(scene)) {
            return MOOD;
        }
        return GENERAL;
    }
}
