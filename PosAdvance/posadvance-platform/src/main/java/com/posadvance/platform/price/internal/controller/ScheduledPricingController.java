package com.posadvance.platform.price.internal.controller;

import com.posadvance.platform.price.internal.service.PricePageables;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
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
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING + ",PRICING_MANAGE,PRICE_MANAGEMENT", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> createScheduledPricing(
            @Valid @RequestBody ScheduledPricingRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        ScheduledPricingResponse response = scheduledPricingService.createScheduledPricing(request, contextType, contextId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Tạo lịch giá thành công"));
    }

    @PutMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING + ",PRICING_MANAGE,PRICE_MANAGEMENT", resourceType = "PRICE", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> updateScheduledPricing(
            @PathVariable String id,
            @Valid @RequestBody ScheduledPricingRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        ScheduledPricingResponse response = scheduledPricingService.updateScheduledPricing(
                id, request, contextType, contextId, true);
        return ResponseEntity.ok(ApiResponse.ok(response, "Cập nhật lịch giá thành công"));
    }

    @PostMapping({"/{id}/publish", "/{id}/activate"})
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING + ",PRICING_MANAGE,PRICE_MANAGEMENT", resourceType = "PRICE", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> publishScheduledPricing(
            @PathVariable String id,
            @RequestParam(required = false) Long expectedVersion,
            @RequestParam(required = false) String reason,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        ScheduledPricingResponse response = scheduledPricingService.activateScheduledPricing(
                id, expectedVersion, reason, contextType, contextId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Xuất bản lịch giá thành công"));
    }

    @PostMapping("/{id}/cancel")
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING + ",PRICING_MANAGE,PRICE_MANAGEMENT", resourceType = "PRICE", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> cancelScheduledPricing(
            @PathVariable String id,
            @RequestParam(required = false) Long expectedVersion,
            @RequestParam(required = false) String reason,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        ScheduledPricingResponse response = scheduledPricingService.cancelScheduledPricing(
                id, expectedVersion, reason, contextType, contextId, false);
        return ResponseEntity.ok(ApiResponse.ok(response, "Hủy lịch giá thành công"));
    }

    @PostMapping("/{id}/early-stop")
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING + ",PRICING_MANAGE,PRICE_MANAGEMENT", resourceType = "PRICE", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> earlyStopScheduledPricing(
            @PathVariable String id,
            @RequestParam(required = false) Long expectedVersion,
            @RequestParam(required = false) String reason,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        return ResponseEntity.ok(ApiResponse.ok(
                scheduledPricingService.earlyStopScheduledPricing(
                        id, expectedVersion, reason, contextType, contextId),
                "Dừng sớm lịch giá thành công"));
    }

    @GetMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ,PRICING_MANAGE", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> getScheduledPricingById(
            @PathVariable String id,
            @RequestParam(required = false) String merchantId,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        ScheduledPricingResponse response = scheduledPricingService.getScheduledPricingById(
                id, merchantId, contextType, contextId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy thông tin lịch giá thành công"));
    }

    @GetMapping
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ,PRICING_MANAGE", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Page<ScheduledPricingResponse>>> searchScheduledPricing(
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String merchantProductId,
            @RequestParam(required = false) PricingMode pricingMode,
            @RequestParam(required = false) PricingStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String merchantId,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        Pageable pageable = PricePageables.recentFirst(page, size);
        Page<ScheduledPricingResponse> results = scheduledPricingService.searchScheduledPricing(
                storeId, merchantProductId, pricingMode, status, pageable,
                merchantId, contextType, contextId);
        return ResponseEntity.ok(ApiResponse.ok(results, "Lấy danh sách lịch giá thành công"));
    }
}
