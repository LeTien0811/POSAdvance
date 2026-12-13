package com.posadvance.platform.price.internal.controller;

import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.price.api.dto.request.PriceAdoptionContracts.*;
import com.posadvance.platform.price.internal.service.PriceAdoptionService;
import com.posadvance.platform.common.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/prices/stores/{storeId}/adoptions")
@RequiredArgsConstructor
public class PriceAdoptionController {
    private final PriceAdoptionService service;

    @PostMapping
    @RequirePermission(action = CatalogPermissions.PRICE_MANAGEMENT, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Snapshot>> adopt(@PathVariable String storeId,
            @Valid @RequestBody AdoptRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(service.adopt(storeId, request), "Price adopted"));
    }

    @GetMapping("/{id}/preview")
    @RequirePermission(action = CatalogPermissions.PRICE_MANAGEMENT, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Preview>> preview(@PathVariable String storeId, @PathVariable String id) {
        return ResponseEntity.ok(ApiResponse.ok(service.preview(storeId, id), "Price sync preview"));
    }

    @PostMapping("/{id}/refresh")
    @RequirePermission(action = CatalogPermissions.PRICE_MANAGEMENT, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Snapshot>> refresh(@PathVariable String storeId, @PathVariable String id,
            @Valid @RequestBody SyncRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.refresh(storeId, id, request), "Price subscription processed"));
    }

    @PostMapping("/{id}/approve")
    @RequirePermission(action = CatalogPermissions.PRICE_MANAGEMENT, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Snapshot>> approve(@PathVariable String storeId, @PathVariable String id,
            @Valid @RequestBody SyncRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.approve(storeId, id, request), "Price subscription processed"));
    }

    @PostMapping("/{id}/stop")
    @RequirePermission(action = CatalogPermissions.PRICE_MANAGEMENT, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Snapshot>> stop(@PathVariable String storeId, @PathVariable String id,
            @Valid @RequestBody StopRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.stop(storeId, id, request), "Price subscription stopped"));
    }
}
