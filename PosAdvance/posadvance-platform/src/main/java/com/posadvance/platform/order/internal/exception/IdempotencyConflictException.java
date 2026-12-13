package com.posadvance.platform.order.internal.exception;

import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Thrown when an idempotency key is reused with a different request payload,
 * violating the idempotency contract (HTTP 409 Conflict).
 */
public class IdempotencyConflictException extends BusinessException {
    public IdempotencyConflictException(String message) {
        super(message, HttpStatus.CONFLICT);
    }
}
