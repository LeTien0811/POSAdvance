package com.posadvance.platform.price.internal.controller;

import com.posadvance.platform.price.internal.service.PricePageables;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.price.api.dto.request.ScheduledPricingRequest;
import com.posadvance.platform.price.api.dto.response.ScheduledPricingResponse;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.enums.PricingStatus;
import com.posadvance.platform.price.internal.service.ScheduledPricingService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/prices/schedules")
@RequiredArgsConstructor
public class ScheduledPricingController {

    private final ScheduledPricingService scheduledPricingService;

    @PostMapping
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> createScheduledPricing(
            @Valid @RequestBody ScheduledPricingRequest request) {
        ScheduledPricingResponse response = scheduledPricingService.createScheduledPricing(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Tạo lịch giá thành công"));
    }

    @PutMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING, resourceType = "PRICE", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> updateScheduledPricing(
            @PathVariable String id,
            @Valid @RequestBody ScheduledPricingRequest request) {
        ScheduledPricingResponse response = scheduledPricingService.updateScheduledPricing(id, request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Cập nhật lịch giá thành công"));
    }

    @PostMapping("/{id}/publish")
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING, resourceType = "PRICE", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> publishScheduledPricing(
            @PathVariable String id) {
        ScheduledPricingResponse response = scheduledPricingService.publishScheduledPricing(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Xuất bản lịch giá thành công"));
    }

    @PostMapping("/{id}/cancel")
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING, resourceType = "PRICE", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> cancelScheduledPricing(
            @PathVariable String id) {
        ScheduledPricingResponse response = scheduledPricingService.cancelScheduledPricing(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Hủy lịch giá thành công"));
    }

    @GetMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> getScheduledPricingById(
            @PathVariable String id) {
        ScheduledPricingResponse response = scheduledPricingService.getScheduledPricingById(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy thông tin lịch giá thành công"));
    }

    @GetMapping
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Page<ScheduledPricingResponse>>> searchScheduledPricing(
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String merchantProductId,
            @RequestParam(required = false) PricingMode pricingMode,
            @RequestParam(required = false) PricingStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Pageable pageable = PricePageables.recentFirst(page, size);
        Page<ScheduledPricingResponse> results = scheduledPricingService.searchScheduledPricing(
                storeId, merchantProductId, pricingMode, status, pageable);
        return ResponseEntity.ok(ApiResponse.ok(results, "Lấy danh sách lịch giá thành công"));
    }
}
