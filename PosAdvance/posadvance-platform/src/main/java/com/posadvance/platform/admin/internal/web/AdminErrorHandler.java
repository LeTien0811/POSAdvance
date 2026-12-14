package com.posadvance.platform.admin.internal.web;

import com.posadvance.platform.admin.api.AdminContracts.Error;
import java.time.Instant;
import java.util.Set;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(basePackages = "com.posadvance.platform.admin.internal.web")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AdminErrorHandler {
    private static final Set<String> SYSTEM_CONTEXT_HEADERS = Set.of("X-Admin-Scope", "X-System-Membership-Id");

    @ExceptionHandler(ApiProblem.class)
    ResponseEntity<Error> problem(ApiProblem p) {
        return ResponseEntity.status(p.status()).body(new Error(p.code(), p.getMessage(), Instant.now()));
    }

    /**
     * Thiếu header ngữ cảnh hệ thống (X-Admin-Scope / X-System-Membership-Id) trên /api/v1/admin/**
     * tương ứng actor không có ngữ cảnh System hợp lệ -> 403 FORBIDDEN thay vì 400 SYS_400.
     * Các header thiếu khác hoặc payload/UUID sai định dạng vẫn giữ 400 INVALID_INPUT.
     */
    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<Error> missingHeader(MissingRequestHeaderException ex) {
        if (SYSTEM_CONTEXT_HEADERS.contains(ex.getHeaderName())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new Error("FORBIDDEN", "Access denied", Instant.now()));
        }
        return ResponseEntity.badRequest()
                .body(new Error("INVALID_INPUT", "Missing required request header", Instant.now()));
    }

    @ExceptionHandler({ MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class })
    ResponseEntity<Error> malformedInput(Exception ex) {
        return ResponseEntity.badRequest()
                .body(new Error("INVALID_INPUT", "Invalid request input", Instant.now()));
    }

    @ExceptionHandler({ ObjectOptimisticLockingFailureException.class, DataIntegrityViolationException.class })
    ResponseEntity<Error> conflict(Exception ex) {
        return ResponseEntity.status(409)
                .body(new Error("CONFLICT", "Concurrent update or database constraint conflict", Instant.now()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Error> validation(MethodArgumentNotValidException ex) {
        return ResponseEntity.badRequest().body(new Error("INVALID_INPUT", "Request validation failed", Instant.now()));
    }
}
