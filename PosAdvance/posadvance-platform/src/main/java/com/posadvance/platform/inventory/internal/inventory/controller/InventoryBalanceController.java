package com.posadvance.platform.inventory.internal.inventory.controller;

import com.posadvance.platform.inventory.internal.inventory.service.InventoryPageable;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.inventory.internal.inventory.dto.response.InventoryBalanceResponse;
import com.posadvance.platform.inventory.internal.inventory.service.InventoryBalanceService;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/inventory")
@RequiredArgsConstructor
public class InventoryBalanceController {

    private final InventoryBalanceService balanceService;

    @GetMapping("/balances")
    @RequirePermission(action = CatalogPermissions.INVENTORY_OVERVIEW, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<InventoryBalanceResponse>>> getBalances(
            @RequestParam(required = false) String storeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = InventoryPageable.of(page, size);
        Page<InventoryBalanceResponse> result = balanceService.getBalances(storeId, pageable);
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách tồn kho thành công"));
    }

    @GetMapping("/balances/{productId}")
    @RequirePermission(action = CatalogPermissions.INVENTORY_OVERVIEW, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<InventoryBalanceResponse>> getBalance(
            @PathVariable String productId,
            @RequestParam String storeId) {
        InventoryBalanceResponse response = balanceService.getBalance(storeId, productId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy chi tiết tồn kho sản phẩm thành công"));
    }
}
