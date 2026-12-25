package com.payflow.exception;

import java.time.Instant;
import java.util.Map;

public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        Map<String, String> validationErrors
) {
    public static ApiErrorResponse of(int status, String error, String message, String path) {
        return new ApiErrorResponse(Instant.now(), status, error, message, path, null);
    }

    public static ApiErrorResponse validation(int status, String message, String path, Map<String, String> errors) {
        return new ApiErrorResponse(Instant.now(), status, "Bad Request", message, path, errors);
    }
}
