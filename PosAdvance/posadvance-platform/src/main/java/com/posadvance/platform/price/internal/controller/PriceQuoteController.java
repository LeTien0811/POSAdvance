package com.posadvance.platform.price.internal.controller;

import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.catalog.api.dto.PriceBatchQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceBatchQuoteResponse;
import com.posadvance.platform.catalog.api.dto.PriceQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.price.internal.service.PriceCalculationService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/prices/quotes")
@RequiredArgsConstructor
public class PriceQuoteController {

    private final PriceCalculationService priceCalculationService;

    @PostMapping("/quote")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<PriceQuoteResponse>> calculatePrice(
            @Valid @RequestBody PriceQuoteRequest request) {
        PriceQuoteResponse response = priceCalculationService.calculatePrice(request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Báo giá sản phẩm thành công"));
    }

    @PostMapping("/batch")
    @RequirePermission(action = CatalogPermissions.PRICE_CATALOG, resourceType = "PRICE")
    public ResponseEntity<ApiResponse<PriceBatchQuoteResponse>> calculateBatch(
            @Valid @RequestBody PriceBatchQuoteRequest request) {
        PriceBatchQuoteResponse response = priceCalculationService.calculateBatch(request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Báo giá hàng loạt thành công"));
    }
}
