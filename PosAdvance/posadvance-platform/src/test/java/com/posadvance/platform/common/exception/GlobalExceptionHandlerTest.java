package com.posadvance.platform.common.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Kiểm chứng lỗi thiếu endpoint trả về HTTP 404 SYS_404 thay vì 500 SYS_500. */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void noResourceFoundReturns404InsteadOf500() {
        var ex = new NoResourceFoundException(
                HttpMethod.GET, "/api/v1/authorization/context", "api/v1/authorization/context");
        var response = handler.handleNoResourceFoundException(ex);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("SYS_404", response.getBody().getStatus());
    }
}
