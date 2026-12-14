package com.posadvance.platform.admin.internal.web;

import org.springframework.http.HttpStatus;

public final class ApiProblem extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    private ApiProblem(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static ApiProblem bad(String message) {
        return new ApiProblem(HttpStatus.BAD_REQUEST, "INVALID_INPUT", message);
    }

    public static ApiProblem unauthenticated() {
        return new ApiProblem(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required");
    }

    public static ApiProblem denied() {
        return new ApiProblem(HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied");
    }

    public static ApiProblem notFound(String message) {
        return new ApiProblem(HttpStatus.NOT_FOUND, "NOT_FOUND", message);
    }

    public static ApiProblem conflict(String message) {
        return new ApiProblem(HttpStatus.CONFLICT, "CONFLICT", message);
    }

    public static ApiProblem unavailable(String message) {
        return new ApiProblem(HttpStatus.SERVICE_UNAVAILABLE, "INTEGRATION_UNAVAILABLE", message);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
