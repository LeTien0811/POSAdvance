package com.posadvance.platform.product.internal.system;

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
import com.posadvance.platform.product.internal.system.SystemProductService.PagedSystemProducts;
import com.posadvance.platform.product.internal.system.SystemProductService.SystemProductAdoptions;
import com.posadvance.platform.product.internal.system.SystemProductService.SystemProductDependencies;
import com.posadvance.platform.product.internal.system.SystemProductService.SystemProductView;
import com.posadvance.platform.product.internal.system.SystemProductService.UpsertSystemProductRequest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;

/**
 * API quan tri mau san pham SYSTEM cho System Portal (Dot 3B Commit
 * 2b): quyen SYSTEM_PRODUCT_READ/MANAGE (SYSTEM_ONLY, V5_140; khong
 * co ma legacy SYSTEM cho Product nhu SYSTEM_CATEGORY_MANAGEMENT nen
 * khong gan ma Merchant PRODUCT_TEMPLATE_* vao day), actor mien SYSTEM
 * do provider xac minh. resourceType SYSTEM_PRODUCT da dang ky trong
 * KNOWN_NON_ORGANIZATION_RESOURCE_TYPES de khong RESOURCE_SCOPE_DENIED.
 */
@RestController
@RequestMapping("/api/v1/system/products")
@RequiredArgsConstructor
public class SystemProductController {

    private final SystemProductService service;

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
    @RequirePermission(action = "SYSTEM_PRODUCT_READ,SYSTEM_PRODUCT_MANAGE",
            resourceType = "SYSTEM_PRODUCT")
    public ResponseEntity<ApiResponse<PagedSystemProducts>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String businessActivityCode,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.list(keyword, status, businessActivityCode, page, size)));
    }

    @GetMapping("/{id}")
    @RequirePermission(action = "SYSTEM_PRODUCT_READ,SYSTEM_PRODUCT_MANAGE",
            resourceType = "SYSTEM_PRODUCT", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<SystemProductView>> detail(
            @PathVariable String id) {
        return ResponseEntity.ok(ApiResponse.ok(service.detail(id)));
    }

    @GetMapping("/{id}/dependencies")
    @RequirePermission(action = "SYSTEM_PRODUCT_READ,SYSTEM_PRODUCT_MANAGE",
            resourceType = "SYSTEM_PRODUCT", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<SystemProductDependencies>> dependencies(
            @PathVariable String id) {
        return ResponseEntity.ok(ApiResponse.ok(service.dependencies(id)));
    }

    @GetMapping("/{id}/adoptions")
    @RequirePermission(action = "SYSTEM_PRODUCT_READ,SYSTEM_PRODUCT_MANAGE",
            resourceType = "SYSTEM_PRODUCT", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<SystemProductAdoptions>> adoptions(
            @PathVariable String id) {
        return ResponseEntity.ok(ApiResponse.ok(service.adoptions(id)));
    }

    @PostMapping
    @RequirePermission(action = "SYSTEM_PRODUCT_MANAGE",
            resourceType = "SYSTEM_PRODUCT")
    public ResponseEntity<ApiResponse<SystemProductView>> create(
            @Valid @RequestBody UpsertSystemProductRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(service.create(request), "Created"));
    }

    @PutMapping("/{id}")
    @RequirePermission(action = "SYSTEM_PRODUCT_MANAGE",
            resourceType = "SYSTEM_PRODUCT", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<SystemProductView>> update(
            @PathVariable String id,
            @Valid @RequestBody UpsertSystemProductRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.update(id, request)));
    }

    @PatchMapping("/{id}/status")
    @RequirePermission(action = "SYSTEM_PRODUCT_MANAGE",
            resourceType = "SYSTEM_PRODUCT", resourceIdParam = "id")
    public ResponseEntity<ApiResponse<SystemProductView>> changeStatus(
            @PathVariable String id,
            @Valid @RequestBody ChangeStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.changeStatus(
                id, request.status(), request.requireExpectedVersion(), request.reason())));
    }
}
