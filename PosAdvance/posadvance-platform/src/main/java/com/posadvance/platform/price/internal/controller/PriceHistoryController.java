package com.posadvance.platform.price.internal.controller;

import com.posadvance.platform.price.internal.service.PricePageables;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.price.api.dto.request.PriceHistoryReuseRequest;
import com.posadvance.platform.price.api.dto.response.PriceHistoryResponse;
import com.posadvance.platform.price.api.dto.response.ScheduledPricingResponse;
import com.posadvance.platform.price.internal.enums.PriceChangeType;
import com.posadvance.platform.price.internal.enums.PriceScope;
import com.posadvance.platform.price.internal.service.PriceHistoryService;
import com.posadvance.platform.price.internal.service.ScheduledPricingService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/catalog/prices/history")
@RequiredArgsConstructor
public class PriceHistoryController {

    private final PriceHistoryService priceHistoryService;
    private final ScheduledPricingService scheduledPricingService;

    @GetMapping
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ,PRICING_MANAGE", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Page<PriceHistoryResponse>>> searchHistory(
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String merchantProductId,
            @RequestParam(required = false) String productId,
            @RequestParam(required = false) PriceScope priceScope,
            @RequestParam(required = false) PriceChangeType changeType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Pageable pageable = PricePageables.recentFirst(page, size);
        Page<PriceHistoryResponse> results = priceHistoryService.searchHistory(
                storeId, merchantProductId, productId, priceScope, changeType, fromDate, toDate, pageable);
        return ResponseEntity.ok(ApiResponse.ok(results, "Lấy danh sách lịch sử biến động giá thành công"));
    }

    @GetMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ,PRICING_MANAGE", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<PriceHistoryResponse>> getHistoryById(@PathVariable String id) {
        PriceHistoryResponse response = priceHistoryService.getHistoryById(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy thông tin bản ghi lịch sử giá thành công"));
    }

    @PostMapping("/{id}/reuse")
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING + ",PRICING_MANAGE,PRICE_MANAGEMENT", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> reuseHistory(
            @PathVariable String id,
            @Valid @RequestBody PriceHistoryReuseRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        ScheduledPricingResponse response = scheduledPricingService.reuseFromHistory(
                id, request, contextType, contextId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "ReUse cấu hình giá từ lịch sử thành công"));
    }
}
