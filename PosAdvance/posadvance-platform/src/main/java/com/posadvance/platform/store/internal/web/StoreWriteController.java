package com.posadvance.platform.store.internal.web;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.ratelimit.RateLimit;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.common.security.SecurityUtils;
import java.util.Objects;
import com.posadvance.platform.store.api.StoreWriteApi;
import com.posadvance.platform.store.api.dto.StoreCreateRequest;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import com.posadvance.platform.store.api.dto.StoreUpdateRequest;
import com.posadvance.platform.store.api.dto.UpdateStoreStatusRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stores")
@RequiredArgsConstructor
public class StoreWriteController {
    private final CurrentActorContextProvider actors;
    private final StoreWriteApi writes;
    private final AuthorizationApi authorization;

    @PostMapping
    @RateLimit(value = "create-store", limit = 5, period = 60)
    @RequirePermission(action = "STORE_MANAGEMENT", resourceType = "STORE")
    public ApiResponse<StoreSummaryDto> create(@Valid @RequestBody StoreCreateRequest request) {
        CurrentActorContext actor = actors.current();
        return ApiResponse.ok(writes.createStore(request, actor.merchantId(), actor.membershipId()));
    }

    @PutMapping("/{storeId}")
    @RateLimit(value = "update-store", limit = 10, period = 60)
    @RequirePermission(action = "STORE_MANAGEMENT", resourceType = "STORE", storeIdParam = "storeId")
    public ApiResponse<StoreSummaryDto> update(@PathVariable String storeId,
            @Valid @RequestBody StoreUpdateRequest request) {
        CurrentActorContext actor = actors.current();
        return ApiResponse.ok(writes.updateProfile(storeId, request, actor.merchantId(), actor.membershipId()));
    }

    @PatchMapping("/{storeId}/status")
    @RateLimit(value = "update-store-status", limit = 10, period = 60)
    public ApiResponse<StoreSummaryDto> updateStatus(@PathVariable String storeId,
            @Valid @RequestBody UpdateStoreStatusRequest request,
            @RequestHeader(name = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(name = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        StoreStatus status;
        try {
            status = StoreStatus.valueOf(request.getStatus().trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("STORE_INVALID_STATUS", HttpStatus.BAD_REQUEST);
        }
        if (status == StoreStatus.ACTIVE && contextType != null && "MERCHANT".equalsIgnoreCase(contextType.trim())) {
            return ApiResponse.ok(writes.reactivateStore(storeId, contextType, contextId));
        }
        CurrentActorContext actor = actors.current();
        var decision = authorization.author("STORE_LIFECYCLE_MANAGEMENT", "STORE", null, storeId,
                SecurityUtils.requireAuthenticatedJwt().getSubject());
        if (actor == null || actor.merchantId() == null || actor.membershipId() == null
                || decision == null || !decision.isAllowed()
                || !Objects.equals(actor.merchantId(), decision.merchantId())
                || !Objects.equals(actor.membershipId(), decision.membershipId())) {
            throw new BusinessException("STORE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return ApiResponse.ok(writes.updateStatus(storeId, status, actor.merchantId(), actor.membershipId()));
    }
}
