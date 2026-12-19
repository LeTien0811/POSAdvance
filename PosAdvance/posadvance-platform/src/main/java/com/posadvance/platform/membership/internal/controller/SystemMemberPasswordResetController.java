package com.posadvance.platform.membership.internal.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.posadvance.platform.common.dto.ErrorResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.PasswordResetRetryException;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.Result;
import com.posadvance.platform.membership.internal.passwordreset.SystemMemberPasswordResetFacade;

import lombok.RequiredArgsConstructor;

/**
 * API đặt lại mật khẩu member cho System Portal (commit 2/3), cùng
 * base path danh bạ MB-03. Mã nhạy cảm riêng
 * SYSTEM_MEMBER_PASSWORD_RESET; lý do bắt buộc 1..500. Thành công 200
 * {@code {status: RESET_EMAIL_SENT, maskedEmail, requestedAt}};
 * cooldown/trần 429 kèm header Retry-After (giây) và details.retryAt
 * ISO-8601 UTC để FE hiện thời điểm được gửi lại.
 */
@RestController
@RequestMapping("/api/v1/system/members")
@RequiredArgsConstructor
public class SystemMemberPasswordResetController {

    private final SystemMemberPasswordResetFacade facade;

    public record PasswordResetRequest(String reason) {
    }

    @PostMapping("/{membershipId}/password-reset")
    @RequirePermission(action = "SYSTEM_MEMBER_PASSWORD_RESET", resourceType = "SYSTEM_MEMBER")
    public ResponseEntity<?> reset(@PathVariable String membershipId,
            @RequestBody(required = false) PasswordResetRequest request) {
        try {
            Result result = facade.reset(membershipId,
                    request == null ? null : request.reason());
            return ResponseEntity.ok(result);
        } catch (PasswordResetRetryException ex) {
            ErrorResponse error = new ErrorResponse(ex.getErrorCode(), ex.getMessage(),
                    System.currentTimeMillis());
            error.setDetails(ex.getDetails());
            return ResponseEntity.status(ex.getStatus())
                    .header(HttpHeaders.RETRY_AFTER,
                            String.valueOf(ex.retryAfterSeconds()))
                    .body(error);
        }
    }
}
