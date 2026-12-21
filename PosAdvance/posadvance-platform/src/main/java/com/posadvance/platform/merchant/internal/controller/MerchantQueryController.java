package com.posadvance.platform.merchant.internal.controller;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.merchant.internal.service.MerchantStatusService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequestMapping("/api/v1/merchants")
@RequiredArgsConstructor
public class MerchantQueryController {
    private final MerchantQueryApi merchants;
    private final CurrentActorContextProvider actors;
    private final WorkspaceAccessApi access;
    private final OrganizationBranchApi branches;

    private final MerchantStatusService statuses;

    public record CurrentMerchant(String merchantId, String displayName) { }

    /** Danh sách workspace hiện hành của chính người đang đăng nhập. */
    @GetMapping("/workspaces")
    public List<CurrentMerchant> currentWorkspaces() {
        var actor = actors.current();
        if (actor == null) throw new BusinessException("MERCHANT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        if ("GROUP".equals(actor.membershipScope())) {
            return branches.findActiveMerchantIdsInGroup(actor.groupId()).stream()
                    .flatMap(id -> merchants.findById(id).stream())
                    .filter(MerchantSummaryDto::isActive)
                    .map(merchant -> new CurrentMerchant(merchant.merchantId(), merchant.displayName())).toList();
        }
        access.requireMerchant(actor, actor.merchantId(), false);
        var merchant = merchants.findById(actor.merchantId())
                .orElseThrow(() -> new BusinessException("MERCHANT_NOT_FOUND", HttpStatus.NOT_FOUND));
        return List.of(new CurrentMerchant(merchant.merchantId(), merchant.displayName()));
    }

    /** Danh sách quản trị Chuỗi, tách khỏi danh sách không gian làm việc đang hoạt động. */
    @GetMapping("/manage")
    public List<MerchantStatusService.ManagedMerchant> manage(
            @RequestHeader(name = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(name = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestHeader(name = "X-Merchant-Id", required = false) String legacyMerchantId) {
        var actor = actors.current();
        requireGroupWorkspace(actor, contextType, contextId, legacyMerchantId, branches);
        return statuses.listManaged(actor);
    }

    static void requireGroupWorkspace(CurrentActorContext actor, String contextType, String contextId,
            String legacyMerchantId, OrganizationBranchApi branches) {
        WorkspaceContextHeaders.validateFormat(actor, contextType, contextId);
        // Group membership may still be selected inside a child workspace.
        // Header selectors only narrow this operation; authority stays in the server actor.
        if ((legacyMerchantId != null && !legacyMerchantId.isBlank())
                || (contextType != null && !contextType.isBlank() && !"GROUP".equalsIgnoreCase(contextType.trim()))) {
            throw new BusinessException("MERCHANT_STATUS_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        var resolved = WorkspaceContextHeaders.resolve(actor, contextType, contextId, branches);
        if (!"GROUP".equals(resolved.contextType()) || resolved.merchantId() != null || resolved.storeId() != null
                || actor.merchantId() != null || actor.storeId() != null) {
            throw new BusinessException("MERCHANT_STATUS_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
    }

    @GetMapping("/{merchantId}")
    @RequirePermission(action = "MERCHANT_DIRECTORY", resourceType = "MERCHANT", resourceIdParam = "merchantId")
    public MerchantSummaryDto detail(@PathVariable String merchantId) {
        access.requireMerchant(actors.current(), merchantId, false);
        return merchants.findById(merchantId)
                .orElseThrow(() -> new BusinessException("MERCHANT_NOT_FOUND", HttpStatus.NOT_FOUND));
    }
}
