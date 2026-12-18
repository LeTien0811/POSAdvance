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

    @Test
    void workspaceContextCodeLandsInStatusFieldForFrontend() {
        // Hợp đồng WC-03 cho FE commit 3: err.error.status chứa mã máy đọc,
        // không bị ghi đè BAD_REQ_001; message là câu giải thích.
        var ex = new BusinessException("Ngữ cảnh workspace đã hết hiệu lực.",
                HttpStatus.FORBIDDEN, "WORKSPACE_CONTEXT_REVOKED");
        var response = handler.handleBusinessException(ex);
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("WORKSPACE_CONTEXT_REVOKED", response.getBody().getStatus());
        assertEquals("Ngữ cảnh workspace đã hết hiệu lực.", response.getBody().getMessage());
    }

    @Test
    void businessExceptionWithoutCodeKeepsBadReq001() {
        var response = handler.handleBusinessException(
                new BusinessException("SOME_CODE", HttpStatus.CONFLICT));
        assertNotNull(response.getBody());
        assertEquals("BAD_REQ_001", response.getBody().getStatus());
    }
}
