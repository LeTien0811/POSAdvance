package com.posadvance.platform.finance.internal.exception;

public class PaymentForbiddenException extends RuntimeException {
    public PaymentForbiddenException(String message) {
        super(message);
    }
}
