package com.posadvance.platform.policy.internal.webs;

import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.*;
import com.posadvance.platform.policy.internal.application.PolicyAssignmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

/** All authorization is enforced in the service, including non-HTTP entry points. */
@RestController
@RequestMapping("/api/v1/policies")
@RequiredArgsConstructor
public class PolicyAssignmentController {
    private final PolicyAssignmentService service;

    @PostMapping("/{policyId}/assignments")
    @ResponseStatus(HttpStatus.CREATED)
    public List<PolicyAssignmentResponse> create(@PathVariable UUID policyId,
            @Valid @RequestBody CreatePolicyAssignmentRequest request) {
        return service.create(policyId, request);
    }

    @GetMapping("/{policyId}/assignments")
    public Page<PolicyAssignmentResponse> listPolicy(@PathVariable UUID policyId,
            @RequestParam(required = false) PolicyTargetScope targetScope,
            @RequestParam(required = false) UUID targetStoreId,
            @RequestParam(required = false) PolicyAssignmentStatus status,
            @RequestParam(required = false) PolicyBindingMode bindingMode,
            @RequestParam(required = false) Boolean revoked,
            @PageableDefault(size = 20, sort = {"createdAt", "id"}) Pageable pageable) {
        return service.list(policyId, targetScope, targetStoreId, status, bindingMode, revoked, pageable);
    }

    @GetMapping("/assignments")
    public Page<PolicyAssignmentResponse> listMerchant(
            @RequestParam(required = false) PolicyTargetScope targetScope,
            @RequestParam(required = false) UUID targetStoreId,
            @RequestParam(required = false) PolicyAssignmentStatus status,
            @RequestParam(required = false) PolicyBindingMode bindingMode,
            @RequestParam(required = false) Boolean revoked,
            @PageableDefault(size = 20, sort = {"createdAt", "id"}) Pageable pageable) {
        return service.list(null, targetScope, targetStoreId, status, bindingMode, revoked, pageable);
    }

    @GetMapping("/assignments/{assignmentId}")
    public PolicyAssignmentResponse get(@PathVariable UUID assignmentId) {
        return service.get(assignmentId);
    }

    @PatchMapping("/assignments/{assignmentId}")
    public PolicyAssignmentResponse update(@PathVariable UUID assignmentId,
            @Valid @RequestBody UpdatePolicyAssignmentRequest request) {
        return service.update(assignmentId, request);
    }

    @PatchMapping("/assignments/{assignmentId}/binding")
    public PolicyAssignmentResponse binding(@PathVariable UUID assignmentId,
            @Valid @RequestBody ChangePolicyAssignmentBindingRequest request) {
        return service.changeBinding(assignmentId, request);
    }

    @PostMapping("/assignments/{assignmentId}/enable")
    public PolicyAssignmentResponse enable(@PathVariable UUID assignmentId,
            @Valid @RequestBody PolicyAssignmentActionRequest request) {
        return service.enable(assignmentId, request);
    }

    @PostMapping("/assignments/{assignmentId}/disable")
    public PolicyAssignmentResponse disable(@PathVariable UUID assignmentId,
            @Valid @RequestBody PolicyAssignmentActionRequest request) {
        return service.disable(assignmentId, request);
    }

    @PostMapping("/assignments/{assignmentId}/unassign")
    public PolicyAssignmentResponse unassign(@PathVariable UUID assignmentId,
            @Valid @RequestBody PolicyAssignmentActionRequest request) {
        return service.unassign(assignmentId, request);
    }

    @PostMapping("/assignments/preview")
    public PolicyDistributionPreviewResponse preview(@Valid @RequestBody PreviewPolicyDistributionRequest request) {
        return service.preview(request.policyId(), request.assignment());
    }
}
