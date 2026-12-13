package com.posadvance.platform.common.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class DataConstraintException extends RuntimeException {
    public DataConstraintException(String message) {
        super(message);
    }
}
