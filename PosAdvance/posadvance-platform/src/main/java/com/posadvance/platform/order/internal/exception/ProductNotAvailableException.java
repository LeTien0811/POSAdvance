package com.posadvance.platform.order.internal.exception;

import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class ProductNotAvailableException extends BusinessException {
    public ProductNotAvailableException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
    }
}

