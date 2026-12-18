package com.posadvance.platform.inventory.internal.management.controller;

import com.posadvance.platform.inventory.internal.inventory.service.InventoryPageable;

import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.inventory.internal.management.dto.InventoryMatrixRowDto;
import com.posadvance.platform.inventory.internal.management.dto.InventoryReconciliationDto;
import com.posadvance.platform.inventory.internal.management.dto.InventoryRowDto;
import com.posadvance.platform.inventory.internal.management.dto.InventoryView;
import com.posadvance.platform.inventory.internal.management.service.InventoryManagementService;
import com.posadvance.platform.inventory.internal.management.service.InventoryReconciliationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

/**
 * Controller phục vụ Composite Read APIs cho Quản trị Tồn kho Đa khách thuê
 * (Multi-Tenant Inventory Hub).
 * Hỗ trợ Merchant Overview, Store Overview, Multi-Store Matrix và Cảnh báo hết
 * hàng.
 */
@RestController
@RequestMapping("/api/v1/inventory-management")
@RequiredArgsConstructor
public class InventoryManagementController {

    private final InventoryManagementService inventoryManagementService;
    private final InventoryReconciliationService inventoryReconciliationService;

    /**
     * 1. Lấy danh sách tồn kho tổng hợp (Góc nhìn Merchant toàn chuỗi hoặc Cửa hàng
     * đơn lẻ).
     */
    @GetMapping("/balances")
    @RequirePermission(action = CatalogPermissions.INVENTORY_OVERVIEW, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<InventoryRowDto>>> getInventoryBalances(
            @RequestParam(defaultValue = "MERCHANT") String view,
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "name") String sortBy,
            @RequestParam(defaultValue = "ASC") String sortDirection) {

        Sort sort = Sort.by(Sort.Direction.fromString(sortDirection), sortBy);
        Pageable pageable = InventoryPageable.of(page, size, sort);

        InventoryView inventoryView = InventoryView.valueOf(view);

        Page<InventoryRowDto> result = inventoryManagementService.getInventoryBalances(
                inventoryView, storeId, scope, categoryId, status, keyword, pageable);

        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách tồn kho tổng hợp thành công"));
    }

    /**
     * 2. Lấy Ma trận tồn kho so sánh giữa nhiều cửa hàng (Tối đa 10 cửa hàng).
     */
    @GetMapping("/matrix")
    @RequirePermission(action = CatalogPermissions.INVENTORY_OVERVIEW, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<InventoryMatrixRowDto>>> getInventoryMatrix(
            @RequestParam List<String> storeIds,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {

        Pageable pageable = InventoryPageable.of(page, size);
        Page<InventoryMatrixRowDto> result = inventoryManagementService.getInventoryMatrix(
                storeIds, categoryId, keyword, pageable);

        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy ma trận tồn kho đa chi nhánh thành công"));
    }

    /**
     * 3. Lấy danh sách cảnh báo tồn kho tối thiểu (Dưới ngưỡng an toàn).
     */
    @GetMapping("/low-stock")
    @RequirePermission(action = CatalogPermissions.INVENTORY_OVERVIEW, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<InventoryRowDto>>> getLowStockAlerts(
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) BigDecimal threshold,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {

        Pageable pageable = InventoryPageable.of(page, size);
        Page<InventoryRowDto> result = inventoryManagementService.getLowStockAlerts(storeId, threshold, pageable);

        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách cảnh báo tồn kho thành công"));
    }

    /**
     * 4. Báo cáo đối soát tồn kho độc lập (Reconciliation between Balances and
     * Movements).
     */
    @GetMapping("/reconciliation")
    @RequirePermission(action = CatalogPermissions.INVENTORY_OVERVIEW, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<InventoryReconciliationDto>>> getReconciliation(
            @RequestParam String storeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {

        Pageable pageable = InventoryPageable.of(page, size);
        Page<InventoryReconciliationDto> result = inventoryReconciliationService.reconcileStore(storeId, pageable);

        return ResponseEntity.ok(ApiResponse.ok(result, "Đối soát tồn kho chi nhánh thành công"));
    }
}
