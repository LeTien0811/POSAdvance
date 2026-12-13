package com.posadvance.platform.policy.internal.webs;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.policy.api.PolicyPermission;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.internal.application.PolicyApprovalService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Controller tiếp nhận các yêu cầu trong Quy trình phê duyệt chính sách (PM-03).
 */
@RestController
@RequestMapping("/api/v1/policies")
@Slf4j
@RequiredArgsConstructor
public class PolicyApprovalController {

    private final CurrentActorContextProvider currentActorContextProvider;
    private final PolicyApprovalService approvalService;

    /**
     * Chức năng A: Gửi duyệt phiên bản quy tắc (DRAFT -> PENDING_APPROVAL).
     * POST /api/v1/policies/{policyId}/versions/{versionId}/submit
     */
    @PostMapping("/{policyId}/versions/{versionId}/submit")
    @RequirePermission(action = PolicyPermission.POLICY_MANAGE, resourceType = "POLICY")
    public ResponseEntity<PolicyApprovalActionResponse> submitForApproval(
            @PathVariable("policyId") UUID policyId,
            @PathVariable("versionId") UUID versionId,
            @RequestBody @Valid PolicyApprovalSubmissionRequest request) {

        CurrentActorContext actor = currentActorContextProvider.current();
        if (actor == null) {
            throw new BusinessException("Không tìm thấy thông tin xác thực của Actor", HttpStatus.UNAUTHORIZED);
        }

        PolicyApprovalActionResponse response = approvalService.submitForApproval(policyId, versionId, request, actor);
        return ResponseEntity.ok(response);
    }

    /**
     * Chức năng B: Phê duyệt phiên bản quy tắc (PENDING_APPROVAL -> APPROVED).
     * POST /api/v1/policies/{policyId}/versions/{versionId}/approval/approve
     */
    @PostMapping("/{policyId}/versions/{versionId}/approval/approve")
    @RequirePermission(action = PolicyPermission.POLICY_APPROVE, resourceType = "POLICY")
    public ResponseEntity<PolicyApprovalActionResponse> approvePolicyVersion(
            @PathVariable("policyId") UUID policyId,
            @PathVariable("versionId") UUID versionId,
            @RequestBody @Valid PolicyApprovalDecisionRequest request) {

        CurrentActorContext actor = currentActorContextProvider.current();
        if (actor == null) {
            throw new BusinessException("Không tìm thấy thông tin xác thực của Actor", HttpStatus.UNAUTHORIZED);
        }

        PolicyApprovalActionResponse response = approvalService.approvePolicyVersion(policyId, versionId, request, actor);
        return ResponseEntity.ok(response);
    }

    /**
     * Chức năng C: Từ chối phiên bản quy tắc (PENDING_APPROVAL -> REJECTED).
     * POST /api/v1/policies/{policyId}/versions/{versionId}/approval/reject
     */
    @PostMapping("/{policyId}/versions/{versionId}/approval/reject")
    @RequirePermission(action = PolicyPermission.POLICY_APPROVE, resourceType = "POLICY")
    public ResponseEntity<PolicyApprovalActionResponse> rejectPolicyVersion(
            @PathVariable("policyId") UUID policyId,
            @PathVariable("versionId") UUID versionId,
            @RequestBody @Valid PolicyApprovalDecisionRequest request) {

        CurrentActorContext actor = currentActorContextProvider.current();
        if (actor == null) {
            throw new BusinessException("Không tìm thấy thông tin xác thực của Actor", HttpStatus.UNAUTHORIZED);
        }

        PolicyApprovalActionResponse response = approvalService.rejectPolicyVersion(policyId, versionId, request, actor);
        return ResponseEntity.ok(response);
    }

    /**
     * Chức năng D: Tra cứu lịch sử phê duyệt của một PolicyVersion.
     * GET /api/v1/policies/{policyId}/versions/{versionId}/approval-history
     */
    @GetMapping("/{policyId}/versions/{versionId}/approval-history")
    @RequirePermission(action = PolicyPermission.POLICY_AUDIT, resourceType = "POLICY")
    public ResponseEntity<PolicyApprovalHistoryResponse> getApprovalHistory(
            @PathVariable("policyId") UUID policyId,
            @PathVariable("versionId") UUID versionId) {

        CurrentActorContext actor = currentActorContextProvider.current();
        if (actor == null) {
            throw new BusinessException("Không tìm thấy thông tin xác thực của Actor", HttpStatus.UNAUTHORIZED);
        }

        PolicyApprovalHistoryResponse response = approvalService.getApprovalHistory(policyId, versionId, actor);
        return ResponseEntity.ok(response);
    }

    /**
     * Chức năng E: Xuất bản phiên bản quy tắc đã được APPROVED (APPROVED -> PUBLISHED).
     * POST /api/v1/policies/{policyId}/versions/{versionId}/publish
     */
    @PostMapping("/{policyId}/versions/{versionId}/publish")
    @RequirePermission(action = PolicyPermission.POLICY_PUBLICATION, resourceType = "POLICY")
    public ResponseEntity<PolicyApprovalActionResponse> publishApproved(
            @PathVariable("policyId") UUID policyId,
            @PathVariable("versionId") UUID versionId,
            @RequestBody @Valid PolicyPublicationRequest request) {

        CurrentActorContext actor = currentActorContextProvider.current();
        if (actor == null) {
            throw new BusinessException("Không tìm thấy thông tin xác thực của Actor", HttpStatus.UNAUTHORIZED);
        }

        PolicyApprovalActionResponse response = approvalService.publishApproved(policyId, versionId, request, actor);
        return ResponseEntity.ok(response);
    }
}
