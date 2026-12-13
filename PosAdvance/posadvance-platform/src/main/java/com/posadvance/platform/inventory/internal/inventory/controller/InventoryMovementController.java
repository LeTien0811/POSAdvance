package com.posadvance.platform.inventory.internal.inventory.controller;

import com.posadvance.platform.inventory.internal.inventory.service.InventoryPageable;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.inventory.internal.inventory.dto.response.InventoryMovementResponse;
import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import com.posadvance.platform.inventory.internal.inventory.service.InventoryMovementService;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/catalog/inventory")
@RequiredArgsConstructor
public class InventoryMovementController {

    private final InventoryMovementService movementService;

    @GetMapping("/movements")
    @RequirePermission(action = CatalogPermissions.INVENTORY_MOVEMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<InventoryMovementResponse>>> searchMovements(
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String productId,
            @RequestParam(required = false) MovementType movementType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = InventoryPageable.of(page, size);
        Page<InventoryMovementResponse> result = movementService.searchMovements(
                storeId, productId, movementType, fromDate, toDate, pageable);
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy lịch sử biến động kho thành công"));
    }
}
