package com.posadvance.platform.inventory.internal.management.controller;

import com.posadvance.platform.inventory.internal.inventory.service.InventoryPageable;

import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.inventory.internal.management.dto.InventoryReconciliationDto;
import com.posadvance.platform.inventory.internal.management.service.InventoryReconciliationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/inventory/reconciliation")
@RequiredArgsConstructor
public class InventoryReconciliationController {

    private final InventoryReconciliationService reconciliationService;

    @GetMapping
    @RequirePermission(action = CatalogPermissions.INVENTORY_OVERVIEW, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<InventoryReconciliationDto>>> reconcileStore(
            @RequestParam String storeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = InventoryPageable.of(page, size);
        Page<InventoryReconciliationDto> result = reconciliationService.reconcileStore(storeId, pageable);
        return ResponseEntity.ok(ApiResponse.ok(result, "Đối soát biến động tồn kho chi nhánh thành công"));
    }
}
