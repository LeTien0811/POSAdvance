package com.posadvance.platform.IdentityProvisioning.exception;

public class InvalidKafkaEventException extends RuntimeException {

    public InvalidKafkaEventException(
            String message,
            Throwable cause) {

        super(message, cause);
    }
}
