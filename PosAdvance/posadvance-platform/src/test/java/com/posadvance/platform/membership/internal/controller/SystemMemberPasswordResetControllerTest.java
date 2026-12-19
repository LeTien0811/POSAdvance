package com.posadvance.platform.membership.internal.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.dto.ErrorResponse;
import com.posadvance.platform.membership.internal.controller.SystemMemberPasswordResetController.PasswordResetRequest;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.PasswordResetRetryException;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.Result;
import com.posadvance.platform.membership.internal.passwordreset.SystemMemberPasswordResetFacade;

/**
 * Unit test controller reset: 200 passthrough và 429 kèm header
 * Retry-After + details.retryAt ISO-8601 UTC.
 */
class SystemMemberPasswordResetControllerTest {

    private SystemMemberPasswordResetFacade facadeReturning(Result result,
            RuntimeException failure) {
        return new SystemMemberPasswordResetFacade(null, null, null, null) {
            @Override
            public Result reset(String membershipId, String reason) {
                if (failure != null) {
                    throw failure;
                }
                return result;
            }
        };
    }

    @Test
    void successReturnsResetEmailSent() {
        var controller = new SystemMemberPasswordResetController(facadeReturning(
                new Result("RESET_EMAIL_SENT", "ha•••@example.test",
                        Instant.parse("2026-12-19T01:00:00Z")), null));
        var response = controller.reset("member-2",
                new PasswordResetRequest("quen mat khau"));
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("RESET_EMAIL_SENT", ((Result) response.getBody()).status());
        assertEquals("ha•••@example.test",
                ((Result) response.getBody()).maskedEmail());
    }

    @Test
    void cooldownReturns429WithRetryAfterHeaderAndRetryAt() {
        Instant now = Instant.now();
        Instant retryAt = now.plusSeconds(240);
        var controller = new SystemMemberPasswordResetController(facadeReturning(
                null, new PasswordResetRetryException("PASSWORD_RESET_COOLDOWN",
                        HttpStatus.TOO_MANY_REQUESTS, retryAt, now)));
        var response = controller.reset("member-2",
                new PasswordResetRequest("quen mat khau"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, response.getStatusCode());
        String header = response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER);
        assertTrue(header != null && Long.parseLong(header) >= 239
                && Long.parseLong(header) <= 240);
        ErrorResponse body = (ErrorResponse) response.getBody();
        assertEquals("PASSWORD_RESET_COOLDOWN", body.getStatus());
        @SuppressWarnings("unchecked")
        Map<String, Object> details = (Map<String, Object>) body.getDetails();
        assertEquals(retryAt.toString(), details.get("retryAt"));
    }
}
