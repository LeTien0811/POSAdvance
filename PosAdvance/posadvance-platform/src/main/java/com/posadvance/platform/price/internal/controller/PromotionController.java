package com.posadvance.platform.price.internal.controller;

import com.posadvance.platform.price.internal.service.PricePageables;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.price.api.dto.request.PromotionRequest;
import com.posadvance.platform.price.api.dto.response.PromotionResponse;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;
import com.posadvance.platform.price.internal.service.PromotionService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/prices/promotions")
@RequiredArgsConstructor
public class PromotionController {

    private final PromotionService promotionService;

    @PostMapping
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGEMENT, resourceType = "PROMOTION")
    public ResponseEntity<ApiResponse<PromotionResponse>> createPromotion(
            @Valid @RequestBody PromotionRequest request) {
        PromotionResponse response = promotionService.createPromotion(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Tạo chương trình khuyến mãi thành công"));
    }

    @PutMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGEMENT, resourceType = "PROMOTION", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<PromotionResponse>> updatePromotion(
            @PathVariable String id,
            @Valid @RequestBody PromotionRequest request) {
        PromotionResponse response = promotionService.updatePromotion(id, request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Cập nhật chương trình khuyến mãi thành công"));
    }

    @PostMapping("/{id}/publish")
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGEMENT, resourceType = "PROMOTION", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<PromotionResponse>> publishPromotion(
            @PathVariable String id) {
        PromotionResponse response = promotionService.publishPromotion(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Xuất bản chương trình khuyến mãi thành công"));
    }

    @PostMapping("/{id}/cancel")
    @RequirePermission(action = CatalogPermissions.PROMOTION_MANAGEMENT, resourceType = "PROMOTION", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<PromotionResponse>> cancelPromotion(
            @PathVariable String id) {
        PromotionResponse response = promotionService.cancelPromotion(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Hủy chương trình khuyến mãi thành công"));
    }

    @GetMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.PROMOTION_CATALOG + ",PROMOTION_READ", resourceType = "PROMOTION")
    public ResponseEntity<ApiResponse<PromotionResponse>> getPromotionById(
            @PathVariable String id) {
        PromotionResponse response = promotionService.getPromotionById(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy thông tin chương trình khuyến mãi thành công"));
    }

    @GetMapping
    @RequirePermission(action = CatalogPermissions.PROMOTION_CATALOG + ",PROMOTION_READ", resourceType = "PROMOTION")
    public ResponseEntity<ApiResponse<Page<PromotionResponse>>> searchPromotions(
            @RequestParam(required = false) PromotionStatus status,
            @RequestParam(required = false) PromotionScopeType scopeType,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Pageable pageable = PricePageables.recentFirst(page, size);
        Page<PromotionResponse> results = promotionService.searchPromotions(status, scopeType, keyword, pageable);
        return ResponseEntity.ok(ApiResponse.ok(results, "Lấy danh sách chương trình khuyến mãi thành công"));
    }
}
