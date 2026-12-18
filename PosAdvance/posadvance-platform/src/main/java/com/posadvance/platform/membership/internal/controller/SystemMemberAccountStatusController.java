package com.posadvance.platform.membership.internal.controller;

import java.time.Instant;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.Result;
import com.posadvance.platform.membership.internal.accountstatus.SystemMemberAccountStatusFacade;

import lombok.RequiredArgsConstructor;

/**
 * API khóa/mở khóa/đình chỉ/gỡ đình chỉ member cho System Portal
 * (commit 2/4), cùng base path danh bạ MB-03. Khóa/mở dùng
 * SYSTEM_MEMBER_MANAGE, đình chỉ/gỡ dùng mã nhạy cảm riêng
 * SYSTEM_MEMBER_SUSPEND. Lý do bắt buộc 1..500, expectedVersion lệch
 * 409, trùng trạng thái trả 200 UNCHANGED.
 */
@RestController
@RequestMapping("/api/v1/system/members")
@RequiredArgsConstructor
public class SystemMemberAccountStatusController {

    private final SystemMemberAccountStatusFacade facade;

    public record StatusChangeRequest(String reason, Long expectedVersion) {
    }

    public record SuspendRequest(String reason, Instant suspendedUntil,
            Long expectedVersion) {
    }

    @PostMapping("/{membershipId}/lock")
    @RequirePermission(action = "SYSTEM_MEMBER_MANAGE", resourceType = "SYSTEM_MEMBER")
    public Result lock(@PathVariable String membershipId,
            @RequestBody(required = false) StatusChangeRequest request) {
        return facade.lock(membershipId,
                request == null ? null : request.reason(),
                request == null ? null : request.expectedVersion());
    }

    @PostMapping("/{membershipId}/unlock")
    @RequirePermission(action = "SYSTEM_MEMBER_MANAGE", resourceType = "SYSTEM_MEMBER")
    public Result unlock(@PathVariable String membershipId,
            @RequestBody(required = false) StatusChangeRequest request) {
        return facade.unlock(membershipId,
                request == null ? null : request.reason(),
                request == null ? null : request.expectedVersion());
    }

    @PostMapping("/{membershipId}/suspend")
    @RequirePermission(action = "SYSTEM_MEMBER_SUSPEND", resourceType = "SYSTEM_MEMBER")
    public Result suspend(@PathVariable String membershipId,
            @RequestBody(required = false) SuspendRequest request) {
        return facade.suspend(membershipId,
                request == null ? null : request.reason(),
                request == null ? null : request.suspendedUntil(),
                request == null ? null : request.expectedVersion());
    }

    @PostMapping("/{membershipId}/unsuspend")
    @RequirePermission(action = "SYSTEM_MEMBER_SUSPEND", resourceType = "SYSTEM_MEMBER")
    public Result unsuspend(@PathVariable String membershipId,
            @RequestBody(required = false) StatusChangeRequest request) {
        return facade.unsuspend(membershipId,
                request == null ? null : request.reason(),
                request == null ? null : request.expectedVersion());
    }
}
