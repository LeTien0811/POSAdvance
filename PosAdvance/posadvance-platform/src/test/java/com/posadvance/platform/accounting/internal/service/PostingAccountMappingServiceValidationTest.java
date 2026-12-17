package com.posadvance.platform.accounting.internal.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

/** Kiểm tra định dạng mã tài khoản/phiên bản; không chạm DB. */
class PostingAccountMappingServiceValidationTest {

    private PostingAccountMappingService.CreateMapping valid() {
        return new PostingAccountMappingService.CreateMapping(
                "v2-2027", "1111", "1121", "5111", "33311", "632", "1561",
                LocalDate.of(2027, 1, 1), null);
    }

    @Test
    void acceptsValidMapping() {
        assertDoesNotThrow(() -> PostingAccountMappingService.validate(valid()));
    }

    @Test
    void rejectsSameAccountCodeForTwoRoles() {
        // Tiền mặt trùng doanh thu: bút toán tự triệt tiêu, mất dấu vết vai trò.
        var duplicate = new PostingAccountMappingService.CreateMapping(
                "v2", "1111", "1121", "1111", "33311", null, null,
                LocalDate.of(2027, 1, 1), null);
        assertThrows(ResponseStatusException.class,
                () -> PostingAccountMappingService.validate(duplicate));
    }

    @Test
    void rejectsBadAccountCodeAndHalfOpenPeriod() {
        var badCode = new PostingAccountMappingService.CreateMapping(
                "v2", "1111;DROP", "1121", "5111", "33311", null, null,
                LocalDate.of(2027, 1, 1), null);
        assertThrows(ResponseStatusException.class,
                () -> PostingAccountMappingService.validate(badCode));
        var badReceivable = new PostingAccountMappingService.CreateMapping(
                "v2", "1111", "1121", "5111", "33311", null, null, "131;DROP",
                LocalDate.of(2027, 1, 1), null);
        assertThrows(ResponseStatusException.class,
                () -> PostingAccountMappingService.validate(badReceivable));
        var badPeriod = new PostingAccountMappingService.CreateMapping(
                "v2", "1111", "1121", "5111", "33311", null, null,
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 1));
        assertThrows(ResponseStatusException.class,
                () -> PostingAccountMappingService.validate(badPeriod));
    }
}
