package com.posadvance.platform.product.internal.uom;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDependencySummary;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.CreateSystemUnitCommand;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.PagedUnits;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.UpdateSystemUnitCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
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

/**
 * API quan tri danh muc Don vi tinh chuan cap SYSTEM cho System Portal.
 * Dot 3A Commit 2a: bo header X-Admin-Scope/X-System-Membership-Id tu
 * khai; actor mien SYSTEM do provider xac minh, quyen
 * SYSTEM_UOM_READ/MANAGE song song legacy SYSTEM_UNIT_MANAGEMENT qua
 * @RequirePermission (khuon Category SYSTEM). Tuyet doi khong mo cho
 * Customer.
 */
@RestController
@RequestMapping("/api/v1/system/units")
@RequiredArgsConstructor
public class SystemUnitController {

    private final UnitOfMeasureService service;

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
    @RequirePermission(action = "SYSTEM_UOM_READ,SYSTEM_UOM_MANAGE,SYSTEM_UNIT_MANAGEMENT",
            resourceType = "SYSTEM_UOM")
    public ResponseEntity<ApiResponse<PagedUnits>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String unitGroup,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.listForSystem(keyword, unitGroup, status, page, size)));
    }

    @GetMapping("/{code}/dependencies")
    @RequirePermission(action = "SYSTEM_UOM_READ,SYSTEM_UOM_MANAGE,SYSTEM_UNIT_MANAGEMENT",
            resourceType = "SYSTEM_UOM", resourceIdParam = "code")
    public ResponseEntity<ApiResponse<UnitDependencySummary>> dependencies(
            @PathVariable String code) {
        return ResponseEntity.ok(ApiResponse.ok(service.getUnitDependencies(code)));
    }

    @PostMapping
    @RequirePermission(action = "SYSTEM_UOM_MANAGE,SYSTEM_UNIT_MANAGEMENT",
            resourceType = "SYSTEM_UOM")
    public ResponseEntity<ApiResponse<UnitDto>> create(
            @Valid @RequestBody CreateSystemUnitCommand request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(service.createSystemUnit(request), "Created"));
    }

    @PutMapping("/{code}")
    @RequirePermission(action = "SYSTEM_UOM_MANAGE,SYSTEM_UNIT_MANAGEMENT",
            resourceType = "SYSTEM_UOM", resourceIdParam = "code")
    public ResponseEntity<ApiResponse<UnitDto>> update(
            @PathVariable String code,
            @Valid @RequestBody UpdateSystemUnitCommand request) {
        return ResponseEntity.ok(ApiResponse.ok(service.updateSystemUnit(code, request)));
    }

    @PatchMapping("/{code}/status")
    @RequirePermission(action = "SYSTEM_UOM_MANAGE,SYSTEM_UNIT_MANAGEMENT",
            resourceType = "SYSTEM_UOM", resourceIdParam = "code")
    public ResponseEntity<ApiResponse<UnitDto>> changeStatus(
            @PathVariable String code,
            @Valid @RequestBody ChangeStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.changeSystemUnitStatus(
                code, request.status(), request.requireExpectedVersion(), request.reason())));
    }
}
