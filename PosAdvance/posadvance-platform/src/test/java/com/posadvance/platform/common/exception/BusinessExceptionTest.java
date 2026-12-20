package com.posadvance.platform.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** 6B-1-BE-FIX2: mã máy đọc dùng làm message phải vào errorCode. */
class BusinessExceptionTest {

    @Test
    void machineCodeMessageBecomesErrorCode() {
        var ex = new BusinessException("INSUFFICIENT_STOCK", HttpStatus.CONFLICT);

        assertEquals("INSUFFICIENT_STOCK", ex.getErrorCode());
        assertEquals("INSUFFICIENT_STOCK", ex.getMessage());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    void humanMessageKeepsNullErrorCode() {
        var ex = new BusinessException("Draft Tax evidence access denied", HttpStatus.FORBIDDEN);

        assertNull(ex.getErrorCode());
    }

    @Test
    void explicitErrorCodeIsPreserved() {
        var ex = new BusinessException("Giỏ đã hết hạn", HttpStatus.CONFLICT, "CART_FROZEN_EXPIRED");

        assertEquals("CART_FROZEN_EXPIRED", ex.getErrorCode());
    }
}
