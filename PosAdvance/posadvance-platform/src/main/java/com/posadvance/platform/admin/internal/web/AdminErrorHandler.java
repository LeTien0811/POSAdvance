package com.posadvance.platform.admin.internal.web;

import com.posadvance.platform.admin.api.AdminContracts.Error;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import java.time.Instant;

@RestControllerAdvice(basePackages = "com.posadvance.platform.admin.internal.web")
public class AdminErrorHandler {
    @ExceptionHandler(ApiProblem.class)
    ResponseEntity<Error> problem(ApiProblem p) {
        return ResponseEntity.status(p.status()).body(new Error(p.code(), p.getMessage(), Instant.now()));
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
