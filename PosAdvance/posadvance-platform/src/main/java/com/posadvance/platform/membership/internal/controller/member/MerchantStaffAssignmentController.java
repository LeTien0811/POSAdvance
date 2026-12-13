package com.posadvance.platform.membership.internal.controller.member;

import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.api.working.MemberWorkingWriteApi;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/memberships/assignments/merchant")
@RequiredArgsConstructor
public class MerchantStaffAssignmentController {
    private final MemberWorkingWriteApi workings;

    @DeleteMapping("/{assignmentId}")
    @RequirePermission(action = "MEMBERSHIP_TERMINATION", resourceType = "MEMBERSHIP")
    public ResponseEntity<Void> terminate(@PathVariable String assignmentId) {
        workings.terminateWorking(assignmentId, null);
        return ResponseEntity.noContent().build();
    }
}
