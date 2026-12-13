package com.posadvance.platform.store.internal.web;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.ratelimit.RateLimit;
import com.posadvance.platform.common.security.RequirePermission;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stores")
@RequiredArgsConstructor
public class StoreWriteController {
    private final CurrentActorContextProvider actors;
    private final StoreWriteApi writes;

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
    @RequirePermission(action = "STORE_LIFECYCLE_MANAGEMENT", resourceType = "STORE", storeIdParam = "storeId")
    public ApiResponse<StoreSummaryDto> updateStatus(@PathVariable String storeId,
            @Valid @RequestBody UpdateStoreStatusRequest request) {
        StoreStatus status;
        try {
            status = StoreStatus.valueOf(request.getStatus().trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("STORE_INVALID_STATUS", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = actors.current();
        return ApiResponse.ok(writes.updateStatus(storeId, status, actor.merchantId(), actor.membershipId()));
    }
}
