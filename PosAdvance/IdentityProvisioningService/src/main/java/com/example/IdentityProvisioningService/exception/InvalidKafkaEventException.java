package com.example.IdentityProvisioningService.exception;

public class InvalidKafkaEventException extends RuntimeException {

    public InvalidKafkaEventException(
            String message,
            Throwable cause) {

        super(message, cause);
    }
}
