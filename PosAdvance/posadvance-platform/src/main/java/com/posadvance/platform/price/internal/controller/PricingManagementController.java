package com.posadvance.platform.price.internal.controller;

import com.posadvance.platform.price.internal.service.PricePageables;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.price.api.dto.management.PriceHistoryDetailDto;
import com.posadvance.platform.price.api.dto.management.PricingAuditDto;
import com.posadvance.platform.price.api.dto.management.PriceMatrixRowDto;
import com.posadvance.platform.price.api.dto.management.PricingRowDto;
import com.posadvance.platform.price.api.dto.management.PricingView;
import com.posadvance.platform.price.api.dto.request.ScheduledPricingRequest;
import com.posadvance.platform.price.api.dto.response.ScheduledPricingResponse;
import com.posadvance.platform.price.internal.enums.PriceChangeType;
import com.posadvance.platform.price.internal.enums.PriceScope;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.enums.PricingStatus;
import com.posadvance.platform.price.internal.service.PricingManagementService;
import com.posadvance.platform.price.internal.service.ScheduledPricingService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Controller phục vụ cổng quản lý giá bán tập trung (Multi-Tenant Pricing Management Hub).
 * Cung cấp Composite Read API (Merchant / Store / Matrix), History và Scheduled Pricing.
 */
@RestController
@RequestMapping("/api/v1/pricing-management")
@RequiredArgsConstructor
public class PricingManagementController {

    private final PricingManagementService pricingManagementService;
    private final ScheduledPricingService scheduledPricingService;

    /**
     * Composite Read API cho Bảng giá (Merchant view hoặc Store view).
     */
    /**
     * Bảng giá theo WorkingContext, mỗi dòng một cặp sản phẩm/đơn
     * vị (2b): lọc Category/Điểm/Chuỗi con (merchantId khi ở Hệ
     * Thống)/trạng thái giá priceStatus, tìm literal tên/SKU/đơn
     * vị. Tham số view/scope/status cũ giữ tương thích: status
     * nhận ALL/CONFIGURED/NOT_CONFIGURED/SCHEDULED như priceStatus.
     */
    @GetMapping("/prices")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ,PRICING_MANAGE", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Page<PricingRowDto>>> getPrices(
            @RequestParam(defaultValue = "MERCHANT") PricingView view,
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String priceStatus,
            @RequestParam(required = false) String merchantId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "name") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDirection,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {

        Pageable pageable = PricePageables.productSort(page, size, sortBy, sortDirection);
        String effectivePriceStatus = priceStatus != null ? priceStatus
                : (status != null && java.util.Set.of("ALL", "CONFIGURED",
                        "NOT_CONFIGURED", "SCHEDULED").contains(status.toUpperCase())
                        ? status : null);
        Page<PricingRowDto> results = pricingManagementService.getPricesByContext(
                merchantId, storeId, categoryId, effectivePriceStatus, keyword,
                pageable, contextType, contextId);
        return ResponseEntity.ok(ApiResponse.ok(results, "Lấy danh sách giá sản phẩm thành công"));
    }

    /** Lịch sử audit theo cặp sản phẩm/đơn vị (2b). */
    @GetMapping("/audit-history")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ,PRICING_MANAGE", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Page<PricingAuditDto>>> getAuditHistory(
            @RequestParam String productId,
            @RequestParam String unitCode,
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String merchantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        Pageable pageable = PricePageables.recentFirst(page, size);
        return ResponseEntity.ok(ApiResponse.ok(
                pricingManagementService.getPairAuditHistory(merchantId, storeId,
                        productId, unitCode, pageable, contextType, contextId),
                "Lấy lịch sử thay đổi giá thành công"));
    }

    /**
     * Composite Read API cho Ma trận giá đa cửa hàng (Multi-Store Price Matrix).
     */

    /** DEC-QA-17: POS lookup riêng, DTO tối thiểu, quyền canonical ORDER_CREATE. */
    public record PosProductDto(String productId, String productName, String sku, String unitCode,
            String categoryId, String categoryName, String storeId, String productStatus,
            java.math.BigDecimal effectivePrice, String currencyCode, String restrictedStoreId,
            String productKind, Boolean trackInventory, String vatClassification,
            java.util.List<com.posadvance.platform.product.api.UnitOfMeasureApi.SellingUnitOptionDto> sellingUnits) {}

    @GetMapping("/pos-products")
    @RequirePermission(action = "ORDER_CREATE", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Page<PosProductDto>>> getPosProducts(
            @RequestParam String storeId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PricePageables.productSort(page, size, "name", "asc");
        Page<PricingRowDto> results = pricingManagementService.getPrices(
                PricingView.STORE, storeId, null, null, null, keyword, pageable);
        Page<PosProductDto> minimal = results.map(r -> new PosProductDto(r.productId(), r.productName(), r.sku(),
                r.unitCode(), r.categoryId(), r.categoryName(), r.storeId(), r.productStatus(),
                r.effectivePrice(), r.currencyCode(), r.restrictedStoreId(), r.productKind(),
                r.trackInventory(), r.vatClassification(), r.sellingUnits()));
        return ResponseEntity.ok(ApiResponse.ok(minimal, "Tra cứu sản phẩm POS thành công"));
    }

    @GetMapping("/matrix")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ,PRICING_MANAGE", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Page<PriceMatrixRowDto>>> getPriceMatrix(
            @RequestParam List<String> storeIds,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "name") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDirection,
            @RequestParam(required = false) String merchantId,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {

        Pageable pageable = PricePageables.productSort(page, size, sortBy, sortDirection);

        Page<PriceMatrixRowDto> results = pricingManagementService.getPriceMatrix(
                storeIds, categoryId, keyword, pageable, merchantId, contextType, contextId);

        return ResponseEntity.ok(ApiResponse.ok(results, "Lấy ma trận so sánh giá đa cửa hàng thành công"));
    }

    /**
     * Price History Read API với ngữ cảnh đầy đủ (Tên SP, SKU, Store, Người thay đổi).
     */
    @GetMapping("/history")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ,PRICING_MANAGE", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Page<PriceHistoryDetailDto>>> getPriceHistory(
            @RequestParam(required = false) String productId,
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) PriceScope priceScope,
            @RequestParam(required = false) PriceChangeType changeType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String merchantId,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {

        Pageable pageable = PricePageables.recentFirst(page, size);

        Page<PriceHistoryDetailDto> results = pricingManagementService.getPriceHistory(
                productId, storeId, priceScope, changeType, fromDate, toDate, pageable,
                merchantId, contextType, contextId);

        return ResponseEntity.ok(ApiResponse.ok(results, "Lấy lịch sử biến động giá thành công"));
    }

    /**
     * Quản lý Lịch giá (Scheduled Pricing): Tra cứu danh sách.
     */
    @GetMapping("/scheduled")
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

    /**
     * Tạo mới lịch giá theo thời gian.
     */
    @PostMapping("/scheduled")
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING + ",PRICING_MANAGE,PRICE_MANAGEMENT", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> createScheduledPricing(
            @Valid @RequestBody ScheduledPricingRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {

        ScheduledPricingResponse response = scheduledPricingService.createScheduledPricing(request, contextType, contextId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Thiết lập lịch giá theo thời gian thành công"));
    }

    /**
     * Hủy lịch giá theo thời gian.
     */
    @DeleteMapping("/scheduled/{id}")
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING + ",PRICING_MANAGE,PRICE_MANAGEMENT", resourceType = "PRICE")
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

    @PostMapping("/scheduled/{id}/activate")
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING + ",PRICING_MANAGE,PRICE_MANAGEMENT", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<ScheduledPricingResponse>> activateScheduledPricing(
            @PathVariable String id,
            @RequestParam(required = false) Long expectedVersion,
            @RequestParam(required = false) String reason,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        return ResponseEntity.ok(ApiResponse.ok(
                scheduledPricingService.activateScheduledPricing(
                        id, expectedVersion, reason, contextType, contextId),
                "Kích hoạt lịch giá thành công"));
    }

    @PostMapping("/scheduled/{id}/early-stop")
    @RequirePermission(action = CatalogPermissions.PRICE_SCHEDULING + ",PRICING_MANAGE,PRICE_MANAGEMENT", resourceType = "PRICE")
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
}

