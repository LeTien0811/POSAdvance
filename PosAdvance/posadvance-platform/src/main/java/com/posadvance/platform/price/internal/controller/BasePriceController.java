package com.posadvance.platform.price.internal.controller;

import com.posadvance.platform.price.internal.service.PricePageables;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.price.api.dto.request.MerchantBasePriceRequest;
import com.posadvance.platform.price.api.dto.request.StoreBasePriceRequest;
import com.posadvance.platform.price.api.dto.request.SystemBasePriceRequest;
import com.posadvance.platform.price.api.dto.response.MerchantBasePriceResponse;
import com.posadvance.platform.price.api.dto.response.StoreBasePriceResponse;
import com.posadvance.platform.price.api.dto.response.SystemBasePriceResponse;
import com.posadvance.platform.price.internal.service.BasePriceService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/prices/base")
@RequiredArgsConstructor
public class BasePriceController {

    private final BasePriceService basePriceService;

    // --- SYSTEM PRODUCT BASE PRICE (System Admin only) ---

    @PostMapping("/system")
    @RequirePermission(action = CatalogPermissions.PRICING_SYSTEM_UPDATE, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<SystemBasePriceResponse>> setSystemBasePrice(
            @Valid @RequestBody SystemBasePriceRequest request) {
        SystemBasePriceResponse response = basePriceService.setSystemBasePrice(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Cấu hình giá gốc hệ thống thành công"));
    }

    @GetMapping("/system/{productId}")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<SystemBasePriceResponse>> getSystemBasePrice(
            @PathVariable String productId) {
        SystemBasePriceResponse response = basePriceService.getSystemBasePrice(productId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy giá gốc hệ thống thành công"));
    }

    @GetMapping("/system")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Page<SystemBasePriceResponse>>> getSystemBasePrices(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Pageable pageable = PricePageables.byId(page, size);
        Page<SystemBasePriceResponse> results = basePriceService.getSystemBasePrices(status, pageable);
        return ResponseEntity.ok(ApiResponse.ok(results, "Lấy danh sách giá gốc hệ thống thành công"));
    }

    // --- MERCHANT PRODUCT BASE PRICE ---

    @PostMapping("/merchant")
    @RequirePermission(action = CatalogPermissions.PRICE_MANAGEMENT, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<MerchantBasePriceResponse>> setMerchantBasePrice(
            @Valid @RequestBody MerchantBasePriceRequest request) {
        MerchantBasePriceResponse response = basePriceService.setMerchantBasePrice(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Cấu hình giá gốc Merchant thành công"));
    }

    @GetMapping("/merchant/{merchantProductId}")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<MerchantBasePriceResponse>> getMerchantBasePrice(
            @PathVariable String merchantProductId) {
        MerchantBasePriceResponse response = basePriceService.getMerchantBasePrice(merchantProductId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy giá gốc Merchant thành công"));
    }

    @GetMapping("/merchant")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Page<MerchantBasePriceResponse>>> getMerchantBasePrices(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Pageable pageable = PricePageables.byId(page, size);
        Page<MerchantBasePriceResponse> results = basePriceService.getMerchantBasePrices(status, pageable);
        return ResponseEntity.ok(ApiResponse.ok(results, "Lấy danh sách giá gốc Merchant thành công"));
    }

    // --- STORE PRODUCT BASE PRICE (Store Override) ---

    @PostMapping("/store")
    @RequirePermission(action = CatalogPermissions.PRICE_MANAGEMENT, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<StoreBasePriceResponse>> setStoreBasePrice(
            @Valid @RequestBody StoreBasePriceRequest request) {
        StoreBasePriceResponse response = basePriceService.setStoreBasePrice(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Cấu hình giá ghi đè Store thành công"));
    }

    @GetMapping("/store/{storeId}/{merchantProductId}")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<StoreBasePriceResponse>> getStoreBasePrice(
            @PathVariable String storeId,
            @PathVariable String merchantProductId) {
        StoreBasePriceResponse response = basePriceService.getStoreBasePrice(storeId, merchantProductId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy giá ghi đè Store thành công"));
    }

    @GetMapping("/store/{storeId}")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG + ",PRICING_READ", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<Page<StoreBasePriceResponse>>> getStoreBasePrices(
            @PathVariable String storeId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Pageable pageable = PricePageables.byId(page, size);
        Page<StoreBasePriceResponse> results = basePriceService.getStoreBasePrices(storeId, status, pageable);
        return ResponseEntity.ok(ApiResponse.ok(results, "Lấy danh sách giá ghi đè Store thành công"));
    }

    @DeleteMapping("/store/{storeId}/{merchantProductId}")
    @RequirePermission(action = CatalogPermissions.PRICE_MANAGEMENT, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<String>> deleteStoreBasePrice(
            @PathVariable String storeId,
            @PathVariable String merchantProductId) {
        basePriceService.deleteStoreBasePrice(storeId, merchantProductId);
        return ResponseEntity.ok(ApiResponse.ok("Đã xóa giá ghi đè Store thành công", "Xóa giá Store thành công"));
    }
}
