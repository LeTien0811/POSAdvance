package com.posadvance.platform.order.internal.exception;

import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class PriceNotAvailableException extends BusinessException {
    public PriceNotAvailableException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
    }
}

