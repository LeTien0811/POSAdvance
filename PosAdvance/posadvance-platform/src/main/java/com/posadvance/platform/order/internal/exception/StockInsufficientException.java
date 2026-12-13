package com.posadvance.platform.order.internal.exception;

import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class StockInsufficientException extends BusinessException {

    public StockInsufficientException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
    }
}
