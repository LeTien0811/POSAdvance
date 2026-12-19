package com.posadvance.platform.product.internal.vat;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.api.VatClassificationApi.VatSummaryView;
import com.posadvance.platform.product.internal.vat.VatClassificationService.CreateVatCommand;
import com.posadvance.platform.product.internal.vat.VatClassificationService.PagedVat;
import com.posadvance.platform.product.internal.vat.VatClassificationService.UpdateVatCommand;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;

/**
 * API quan tri phan loai thue GTGT dong cho System Portal (Dot 3A
 * Commit 2b): quyen SYSTEM_VAT_READ/MANAGE, actor mien SYSTEM do
 * provider xac minh. DTO tra effectiveFromEditable/hasDependencies
 * de FE khoa/mo o effectiveFrom dung trang thai phu thuoc.
 */
@RestController
@RequestMapping("/api/v1/system/vat-classifications")
@RequiredArgsConstructor
public class SystemVatController {

    private final VatClassificationService service;

    /** expectedVersion bat buoc (thieu 400, lech 409); version la alias cu. */
    public record ChangeStatusRequest(
            @NotBlank String status,
            Long version,
            Long expectedVersion,
            String reason) {

        Long requireExpectedVersion() {
            return expectedVersion != null ? expectedVersion : version;
        }
    }

    @GetMapping
    @RequirePermission(action = "SYSTEM_VAT_READ,SYSTEM_VAT_MANAGE",
            resourceType = "SYSTEM_VAT")
    public ResponseEntity<ApiResponse<PagedVat>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String taxTreatment,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.listForSystem(keyword, status, taxTreatment, page, size)));
    }

    @GetMapping("/{code}/dependencies")
    @RequirePermission(action = "SYSTEM_VAT_READ,SYSTEM_VAT_MANAGE",
            resourceType = "SYSTEM_VAT", resourceIdParam = "code")
    public ResponseEntity<ApiResponse<Map<String, Object>>> dependencies(
            @PathVariable String code) {
        long count = service.dependenciesForSystem(code);
        return ResponseEntity.ok(ApiResponse.ok(Map.of(
                "code", code, "dependencyCount", count, "totalCount", count)));
    }

    @PostMapping
    @RequirePermission(action = "SYSTEM_VAT_MANAGE", resourceType = "SYSTEM_VAT")
    public ResponseEntity<ApiResponse<VatSummaryView>> create(
            @Valid @RequestBody CreateVatCommand request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(service.createVat(request), "Created"));
    }

    @PutMapping("/{code}")
    @RequirePermission(action = "SYSTEM_VAT_MANAGE",
            resourceType = "SYSTEM_VAT", resourceIdParam = "code")
    public ResponseEntity<ApiResponse<VatSummaryView>> update(
            @PathVariable String code,
            @Valid @RequestBody UpdateVatCommand request) {
        return ResponseEntity.ok(ApiResponse.ok(service.updateVat(code, request)));
    }

    @PatchMapping("/{code}/status")
    @RequirePermission(action = "SYSTEM_VAT_MANAGE",
            resourceType = "SYSTEM_VAT", resourceIdParam = "code")
    public ResponseEntity<ApiResponse<VatSummaryView>> changeStatus(
            @PathVariable String code,
            @Valid @RequestBody ChangeStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.changeVatStatus(
                code, request.status(), request.requireExpectedVersion(), request.reason())));
    }
}
