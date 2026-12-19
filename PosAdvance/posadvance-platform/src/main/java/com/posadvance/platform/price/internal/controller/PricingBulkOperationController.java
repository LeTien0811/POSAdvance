package com.posadvance.platform.price.internal.controller;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.price.api.dto.management.BulkPriceAdjustmentRequest;
import com.posadvance.platform.price.api.dto.management.BulkPriceCommitResponse;
import com.posadvance.platform.price.api.dto.management.BulkPricePreviewResponse;
import com.posadvance.platform.price.internal.service.PricingManagementService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller phục vụ các thao tác điều chỉnh giá hàng loạt (Bulk Price Operations).
 * Quy trình bắt buộc 2 bước: Preview (Dry run) -> Commit (Atomic All-Or-Nothing).
 */
@RestController
@RequestMapping("/api/v1/pricing-management/bulk")
@RequiredArgsConstructor
public class PricingBulkOperationController {

    private final PricingManagementService pricingManagementService;

    /**
     * Bước 1: Xem trước kết quả tính toán điều chỉnh giá hàng loạt (Dry run).
     */
    @PostMapping("/preview")
    @RequirePermission(action = CatalogPermissions.BULK_PRICE_MANAGEMENT + ",PRICING_MANAGE,PRICE_MANAGEMENT", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<BulkPricePreviewResponse>> previewBulkAdjustment(
            @Valid @RequestBody BulkPriceAdjustmentRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {

        BulkPricePreviewResponse preview = pricingManagementService.previewBulkAdjustment(
                request, contextType, contextId);
        return ResponseEntity.ok(ApiResponse.ok(preview, "Xem trước kết quả điều chỉnh giá thành công"));
    }

    /**
     * Bước 2: Xác nhận áp dụng điều chỉnh giá hàng loạt vào Database.
     * Thực thi trong một Transaction duy nhất (All-Or-Nothing).
     */
    @PostMapping("/commit")
    @RequirePermission(action = CatalogPermissions.BULK_PRICE_MANAGEMENT + ",PRICING_MANAGE,PRICE_MANAGEMENT", resourceType = "PRICE")
    public ResponseEntity<ApiResponse<BulkPriceCommitResponse>> commitBulkAdjustment(
            @Valid @RequestBody BulkPriceAdjustmentRequest request,
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {

        BulkPriceCommitResponse response = pricingManagementService.commitBulkAdjustment(
                request, contextType, contextId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Thực hiện điều chỉnh giá hàng loạt thành công"));
    }
}

