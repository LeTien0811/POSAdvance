package com.posadvance.platform.order.internal.exception;

import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class FinanceServiceException extends BusinessException {

    public FinanceServiceException(String message) {
        super(message, HttpStatus.SERVICE_UNAVAILABLE);
    }

    public FinanceServiceException(String message, Throwable cause) {
        super(message + (cause != null ? ": " + cause.getMessage() : ""), HttpStatus.SERVICE_UNAVAILABLE);
    }
}
