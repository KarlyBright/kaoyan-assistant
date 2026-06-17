package com.frontier.kaoyan.backend.common.api;

public record ApiResponse<T>(boolean success, T data, String error, Object meta) {

    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(true, data, null, null);
    }

    public static ApiResponse<Void> successWithoutData() {
        return new ApiResponse<>(true, null, null, null);
    }

    public static ApiResponse<Void> failure(String error) {
        return new ApiResponse<>(false, null, error, null);
    }
}
