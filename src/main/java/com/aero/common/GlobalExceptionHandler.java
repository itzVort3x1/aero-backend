package com.aero.common;

import com.google.common.collect.ImmutableMap;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

/**
 * Normalizes API error responses for Android and iOS clients, including 409 conflict signaling for offline sync.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    public record ApiError(String code, String message, Instant timestamp, ImmutableMap<String, String> details) {
        public static ApiError of(String code, String message) {
            return new ApiError(code, message, Instant.now(), ImmutableMap.of());
        }
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiError> handleStatus(ResponseStatusException ex) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        String code = status != null ? status.name() : "ERROR";
        String msg = ex.getReason() != null ? ex.getReason() : code;
        return ResponseEntity.status(ex.getStatusCode()).body(ApiError.of(code, msg));
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ApiError> handleConflict(OptimisticLockingFailureException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.of("SYNC_CONFLICT", "Record was modified on the server; pull latest state and retry"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex) {
        String msg = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .orElse("Validation failed");
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_ERROR", msg));
    }
}
