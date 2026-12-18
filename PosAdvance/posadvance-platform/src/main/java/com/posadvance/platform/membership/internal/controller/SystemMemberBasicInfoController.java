package com.posadvance.platform.membership.internal.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.internal.basicinfo.MemberBasicInfoEngine.MemberDetail;
import com.posadvance.platform.membership.internal.basicinfo.MemberBasicInfoEngine.RetryResult;
import com.posadvance.platform.membership.internal.basicinfo.MemberBasicInfoEngine.UpdateResult;
import com.posadvance.platform.membership.internal.basicinfo.SystemMemberBasicInfoFacade;

import lombok.RequiredArgsConstructor;

/**
 * API sửa thông tin cơ bản member cho System Portal (MB-03), cùng base path
 * danh bạ. Quyền đọc chi tiết chỉ SYSTEM_MEMBER_READ/MANAGE vì lộ SĐT,
 * không nhận SYSTEM_ACCESS_MANAGE.
 */
@RestController
@RequestMapping("/api/v1/system/members")
@RequiredArgsConstructor
public class SystemMemberBasicInfoController {

    private final SystemMemberBasicInfoFacade facade;

    public record UpdateBasicInfoRequest(String firstName, String lastName, String phone,
            Long expectedVersion, String reason) {
    }

    public record RetryNameSyncRequest(Long expectedNameChangeSeq, String reason) {
    }

    @GetMapping("/{membershipId}")
    @RequirePermission(action = "SYSTEM_MEMBER_READ,SYSTEM_MEMBER_MANAGE", resourceType = "SYSTEM_MEMBER")
    public MemberDetail detail(@PathVariable String membershipId) {
        return facade.detail(membershipId);
    }


    /** PUT vì FE luôn gửi đủ Tên + SĐT; phone vắng mặt/null/rỗng = xóa trắng. */
    @PutMapping("/{membershipId}/basic-info")
    @RequirePermission(action = "SYSTEM_MEMBER_MANAGE", resourceType = "SYSTEM_MEMBER")
    public UpdateResult update(@PathVariable String membershipId,
            @RequestBody UpdateBasicInfoRequest request) {
        return facade.update(membershipId, request.firstName(), request.lastName(),
                request.phone(), request.expectedVersion(), request.reason());
    }


    @PostMapping("/{membershipId}/name-sync/retry")
    @RequirePermission(action = "SYSTEM_MEMBER_MANAGE", resourceType = "SYSTEM_MEMBER")
    public RetryResult retry(@PathVariable String membershipId,
            @RequestBody RetryNameSyncRequest request) {
        return facade.retry(membershipId, request.expectedNameChangeSeq(), request.reason());
    }

}
