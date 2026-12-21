package com.posadvance.platform.store.internal.web;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.ratelimit.RateLimit;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreSearchRequest;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stores")
@RequiredArgsConstructor
public class StoreQueryController {
    private final CurrentActorContextProvider actors;
    private final WorkspaceAccessApi access;
    private final StoreQueryApi stores;
    private final AuthorizationApi authorization;
    private final OrganizationBranchApi branches;
    private final MerchantStoreAssignmentApi bindings;

    @GetMapping
    @RateLimit(value = "get-stores", limit = 30, period = 60)
    @RequirePermission(action = "STORE_DIRECTORY", resourceType = "STORE")
    public ApiResponse<Page<StoreSummaryDto>> search(@RequestParam(required = false) String search,
            @RequestParam(required = false) StoreStatus status, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "false") boolean includeInactive,
            @RequestHeader(name = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(name = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        CurrentActorContext actor = actors.current();
        Optional<List<String>> managedIds = (includeInactive || status == StoreStatus.INACTIVE)
                && contextType != null && "MERCHANT".equalsIgnoreCase(contextType.trim())
                ? inactiveManagementIds(actor, contextType, contextId) : Optional.empty();
        List<String> storeIds = managedIds.orElseGet(() -> access.visibleStoreIds(actor));
        var pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100)), Sort.by("storeName"));
        var query = new StoreSearchRequest(search, status, null, managedIds.isPresent());
        return ApiResponse.ok(stores.searchInStores(storeIds, query, pageable));
    }

    /** Only the explicit management list uses bindings without requiring an ACTIVE target Store. */
    private Optional<List<String>> inactiveManagementIds(CurrentActorContext actor, String contextType, String contextId) {
        var context = WorkspaceContextHeaders.resolve(actor, contextType, contextId, branches);
        if (!context.headerPresent() || !"MERCHANT".equals(context.contextType())
                || actor.merchantId() == null || !actor.merchantId().equals(context.merchantId())
                || actor.storeId() != null || actor.membershipId() == null) {
            throw new BusinessException("STORE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        var decision = authorization.author("STORE_LIFECYCLE_MANAGEMENT", "MERCHANT", context.merchantId(), null,
                SecurityUtils.requireAuthenticatedJwt().getSubject());
        if (decision == null || !decision.isAllowed() || !actor.merchantId().equals(decision.merchantId())
                || !actor.membershipId().equals(decision.membershipId())) {
            // A directory-only user still receives the ordinary operational view.
            return Optional.empty();
        }
        return Optional.of(bindings.findActiveAssignmentsForMerchant(context.merchantId()).stream()
                .map(MerchantStoreAssignmentApi.Binding::storeId).toList());
    }

    @GetMapping("/{storeId}")
    @RateLimit(value = "get-store-detail", limit = 30, period = 60)
    @RequirePermission(action = "STORE_DIRECTORY", resourceType = "STORE", storeIdParam = "storeId")
    public ApiResponse<StoreSummaryDto> detail(@PathVariable String storeId) {
        CurrentActorContext actor = actors.current();
        if (!access.canViewStore(actor, storeId)) {
            throw new BusinessException("STORE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return ApiResponse.ok(stores.findStoreById(storeId)
                .orElseThrow(() -> new BusinessException("STORE_NOT_FOUND", HttpStatus.NOT_FOUND)));
    }

}
