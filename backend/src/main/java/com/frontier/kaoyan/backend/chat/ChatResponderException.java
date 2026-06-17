package com.frontier.kaoyan.backend.chat;

public class ChatResponderException extends RuntimeException {

    private final String code;
    private final boolean retryable;
    private final int statusCode;

    public ChatResponderException(String message, String code, boolean retryable, int statusCode) {
        super(message);
        this.code = code;
        this.retryable = retryable;
        this.statusCode = statusCode;
    }

    public ChatResponderException(String message, String code, boolean retryable, int statusCode, Throwable cause) {
        super(message, cause);
        this.code = code;
        this.retryable = retryable;
        this.statusCode = statusCode;
    }

    public String getCode() {
        return code;
    }

    public boolean isRetryable() {
        return retryable;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
