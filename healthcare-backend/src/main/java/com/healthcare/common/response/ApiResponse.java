package com.healthcare.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

/**
 * Public response envelope shared by the web, Android and iOS clients.
 * Success: {@code { success:true, data, message, timestamp }}.
 * Error:   {@code { success:false, error:{ code, message, details }, timestamp }}.
 * Timestamps are ISO-8601 UTC instants.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonSerialize(using = ApiResponseSerializer.class)
public class ApiResponse<T> {
    private boolean success;
    private T data;
    private String message;
    private ApiError error;

    @Builder.Default
    private Instant timestamp = Instant.now();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public static class ApiError {
        private String code;
        private String message;
        private Map<String, String> details;
    }

    public static <T> ApiResponse<T> success(T data, String message) {
        return ApiResponse.<T>builder()
                .success(true)
                .data(data)
                .message(message)
                .build();
    }

    public static <T> ApiResponse<T> error(String code, String message) {
        return error(code, message, null);
    }

    public static <T> ApiResponse<T> error(String code, String message, Map<String, String> details) {
        return ApiResponse.<T>builder()
                .success(false)
                .error(ApiError.builder().code(code).message(message).details(details).build())
                .build();
    }
}
