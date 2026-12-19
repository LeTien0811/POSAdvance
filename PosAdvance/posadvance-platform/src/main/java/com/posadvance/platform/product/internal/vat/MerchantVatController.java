package com.posadvance.platform.product.internal.vat;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.api.VatClassificationApi.VatSummaryView;
import com.posadvance.platform.product.internal.vat.VatClassificationService.CreateVatCommand;
import com.posadvance.platform.product.internal.vat.VatClassificationService.UpdateVatCommand;

import lombok.RequiredArgsConstructor;

/**
 * API phan loai thue GTGT cho Merchant Portal (Dot 3A Commit 2b):
 * Customer chi doc danh sach dang hieu luc theo quyen catalog/product
 * da seed (gom PRODUCT_MANAGE tu Dot 2); ghi tu Customer luon 403
 * VAT_SYSTEM_ONLY, chi System Portal quan tri.
 */
@RestController
@RequiredArgsConstructor
public class MerchantVatController {

    private final VatClassificationService service;

    @GetMapping("/api/v1/vat-classifications")
    @RequirePermission(
            action = "PRODUCT_READ,PRODUCT_MANAGE,PRODUCT_CATALOG,PRODUCT_MANAGEMENT",
            resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<List<VatSummaryView>>> listActive() {
        return ResponseEntity.ok(ApiResponse.ok(service.listActiveForCustomer()));
    }

    @PostMapping("/api/v1/vat-classifications")
    @RequirePermission(
            action = "PRODUCT_READ,PRODUCT_MANAGE,PRODUCT_CATALOG,PRODUCT_MANAGEMENT",
            resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<VatSummaryView>> create(
            @RequestBody(required = false) CreateVatCommand request) {
        return ResponseEntity.ok(ApiResponse.ok(service.rejectCustomerWrite()));
    }

    @PutMapping("/api/v1/vat-classifications/{code}")
    @RequirePermission(
            action = "PRODUCT_READ,PRODUCT_MANAGE,PRODUCT_CATALOG,PRODUCT_MANAGEMENT",
            resourceType = "PRODUCT", resourceIdParam = "code")
    public ResponseEntity<ApiResponse<VatSummaryView>> update(
            @PathVariable String code,
            @RequestBody(required = false) UpdateVatCommand request) {
        return ResponseEntity.ok(ApiResponse.ok(service.rejectCustomerWrite()));
    }

    @PatchMapping("/api/v1/vat-classifications/{code}/status")
    @RequirePermission(
            action = "PRODUCT_READ,PRODUCT_MANAGE,PRODUCT_CATALOG,PRODUCT_MANAGEMENT",
            resourceType = "PRODUCT", resourceIdParam = "code")
    public ResponseEntity<ApiResponse<VatSummaryView>> changeStatus(
            @PathVariable String code,
            @RequestBody(required = false) Object request) {
        return ResponseEntity.ok(ApiResponse.ok(service.rejectCustomerWrite()));
    }
}
