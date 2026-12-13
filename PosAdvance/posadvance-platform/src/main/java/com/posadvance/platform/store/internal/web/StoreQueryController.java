package com.posadvance.platform.store.internal.web;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.ratelimit.RateLimit;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreSearchRequest;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stores")
@RequiredArgsConstructor
public class StoreQueryController {
    private final CurrentActorContextProvider actors;
    private final WorkspaceAccessApi access;
    private final StoreQueryApi stores;

    @GetMapping
    @RateLimit(value = "get-stores", limit = 30, period = 60)
    @RequirePermission(action = "STORE_DIRECTORY", resourceType = "STORE")
    public ApiResponse<Page<StoreSummaryDto>> search(@RequestParam(required = false) String search,
            @RequestParam(required = false) StoreStatus status, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        CurrentActorContext actor = actors.current();
        List<String> storeIds = access.visibleStoreIds(actor);
        var pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100)), Sort.by("storeName"));
        return ApiResponse.ok(stores.searchInStores(storeIds, new StoreSearchRequest(search, status, null), pageable));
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
