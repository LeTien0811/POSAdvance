package com.posadvance.platform.merchant.internal.controller;

import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.dto.UpdateMerchantRequest;
import com.posadvance.platform.merchant.api.dto.MerchantStatus;
import com.posadvance.platform.merchant.api.merchant.MerchantWriteApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.merchant.internal.service.MerchantStatusService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/merchants")
@RequiredArgsConstructor
public class MerchantWriteController {
    private final MerchantWriteApi merchants;
    private final CurrentActorContextProvider actors;
    private final WorkspaceAccessApi access;
    private final MerchantStatusService statuses;
    private final OrganizationBranchApi branches;

    @PutMapping("/{merchantId}")
    @Transactional
    @RequirePermission(action = "MERCHANT_MANAGEMENT", resourceType = "MERCHANT", resourceIdParam = "merchantId")
    public MerchantSummaryDto update(@PathVariable String merchantId,
            @Valid @RequestBody UpdateMerchantRequest request) {
        var actor = actors.current();
        access.requireMerchant(actor, merchantId, true);
        access.lockWrite("MERCHANT_MANAGEMENT", merchantId, actor.membershipId(), actor.storeId());
        return merchants.updateMerchant(merchantId, request);
    }

    public record StatusRequest(MerchantStatus status, String reason) {}

    /** MER-04: đình chỉ/khôi phục Merchant, provenance theo nguồn đã xác minh. */
    @PatchMapping("/{merchantId}/status")
    public MerchantStatusService.StatusView changeStatus(@PathVariable String merchantId,
            @Valid @RequestBody StatusRequest request,
            @RequestHeader(name = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(name = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestHeader(name = "X-Merchant-Id", required = false) String legacyMerchantId) {
        var actor = actors.current();
        if (actor != null && "GROUP".equals(actor.membershipScope())) {
            MerchantQueryController.requireGroupWorkspace(actor, contextType, contextId, legacyMerchantId, branches);
        }
        return statuses.change(actor, merchantId, request.status(), request.reason());
    }
}
