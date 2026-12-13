package com.posadvance.platform.membership.internal.controller.member;

import com.posadvance.platform.membership.internal.dto.renewal.RenewalDecisionRequest;
import com.posadvance.platform.membership.internal.dto.renewal.RenewalDraftRequest;
import com.posadvance.platform.membership.internal.dto.renewal.RenewalResponse;
import com.posadvance.platform.membership.internal.service.working.RenewalApprovalExecution;
import com.posadvance.platform.membership.internal.service.working.WorkingRenewalService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/memberships/working/renewals")
@RequiredArgsConstructor
public class WorkingRenewalController {
    private final WorkingRenewalService renewals;
    private final RenewalApprovalExecution approval;

    @PostMapping
    public RenewalResponse create(@Valid @RequestBody RenewalDraftRequest request) {
        return renewals.draft(null, request);
    }

    @PatchMapping("/{id}")
    public RenewalResponse edit(@PathVariable String id, @Valid @RequestBody RenewalDraftRequest request) {
        return renewals.draft(id, request);
    }

    @PostMapping("/{id}/submit")
    public RenewalResponse submit(@PathVariable String id, @Valid @RequestBody RenewalDecisionRequest request) {
        return renewals.submitOrCancel(id, request, false);
    }

    @PostMapping("/{id}/return-to-draft")
    public RenewalResponse returnToDraft(@PathVariable String id, @Valid @RequestBody RenewalDecisionRequest request) {
        return renewals.returnUnsignedToDraft(id, request);
    }

    @PostMapping("/{id}/sign")
    public RenewalResponse sign(@PathVariable String id, @Valid @RequestBody RenewalDecisionRequest request) {
        return renewals.respond(id, request, false);
    }

    @PostMapping("/{id}/reject")
    public RenewalResponse reject(@PathVariable String id, @Valid @RequestBody RenewalDecisionRequest request) {
        return renewals.respond(id, request, true);
    }

    @PostMapping("/{id}/approval-request")
    public RenewalResponse submitForReview(@PathVariable String id, @RequestParam @NotBlank String contentHash) {
        return approval.submitForReview(id, contentHash);
    }

    @PostMapping("/{id}/cancel")
    public RenewalResponse cancel(@PathVariable String id, @Valid @RequestBody RenewalDecisionRequest request) {
        return renewals.submitOrCancel(id, request, true);
    }

    @GetMapping("/me")
    public Page<RenewalResponse> own(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return renewals.own(PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)));
    }

    @GetMapping("/managed")
    public Page<RenewalResponse> managed(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return renewals.managed(PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)));
    }

    @GetMapping("/{id}")
    public RenewalResponse detail(@PathVariable String id) {
        return renewals.detail(id);
    }
}
