package com.posadvance.platform.product.internal.uom;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDependencySummary;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.CreateSystemUnitCommand;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.PagedUnits;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.UpdateSystemUnitCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * API quản trị danh mục Đơn vị tính chuẩn cấp SYSTEM cho System Portal.
 * Sử dụng System Authorization riêng (SYSTEM_UNIT_MANAGEMENT); tuyệt đối không mở cho Merchant.
 */
@RestController
@RequestMapping("/api/v1/system/units")
@RequiredArgsConstructor
public class SystemUnitController {

    private final UnitOfMeasureService service;

    public record ChangeStatusRequest(@NotBlank String status, @NotNull Long version) {
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PagedUnits>> list(
            @RequestHeader(value = "X-Admin-Scope", required = false) String adminScope,
            @RequestHeader(value = "X-System-Membership-Id", required = false) UUID systemMembershipId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String unitGroup,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.listForSystem(adminScope, systemMembershipId, keyword, unitGroup, status, page, size)));
    }

    @GetMapping("/{code}/dependencies")
    public ResponseEntity<ApiResponse<UnitDependencySummary>> dependencies(
            @RequestHeader(value = "X-Admin-Scope", required = false) String adminScope,
            @RequestHeader(value = "X-System-Membership-Id", required = false) UUID systemMembershipId,
            @PathVariable String code) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.getUnitDependencies(adminScope, systemMembershipId, code)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<UnitDto>> create(
            @RequestHeader(value = "X-Admin-Scope", required = false) String adminScope,
            @RequestHeader(value = "X-System-Membership-Id", required = false) UUID systemMembershipId,
            @Valid @RequestBody CreateSystemUnitCommand request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(service.createSystemUnit(adminScope, systemMembershipId, request), "Created"));
    }

    @PutMapping("/{code}")
    public ResponseEntity<ApiResponse<UnitDto>> update(
            @RequestHeader(value = "X-Admin-Scope", required = false) String adminScope,
            @RequestHeader(value = "X-System-Membership-Id", required = false) UUID systemMembershipId,
            @PathVariable String code,
            @Valid @RequestBody UpdateSystemUnitCommand request) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.updateSystemUnit(adminScope, systemMembershipId, code, request)));
    }

    @PatchMapping("/{code}/status")
    public ResponseEntity<ApiResponse<UnitDto>> changeStatus(
            @RequestHeader(value = "X-Admin-Scope", required = false) String adminScope,
            @RequestHeader(value = "X-System-Membership-Id", required = false) UUID systemMembershipId,
            @PathVariable String code,
            @Valid @RequestBody ChangeStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.changeSystemUnitStatus(adminScope, systemMembershipId, code, request.status(), request.version())));
    }
}
