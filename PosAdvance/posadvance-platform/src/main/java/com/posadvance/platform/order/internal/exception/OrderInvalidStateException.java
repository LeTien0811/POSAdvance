package com.posadvance.platform.order.internal.exception;

import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class OrderInvalidStateException extends BusinessException {

    public OrderInvalidStateException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
    }
}
