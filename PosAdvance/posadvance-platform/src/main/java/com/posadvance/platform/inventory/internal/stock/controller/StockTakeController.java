package com.posadvance.platform.inventory.internal.stock.controller;

import com.posadvance.platform.inventory.internal.inventory.service.InventoryPageable;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockTakeRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockTakeResponse;
import com.posadvance.platform.inventory.internal.stock.service.StockTakeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/stock-takes")
@RequiredArgsConstructor
public class StockTakeController {

    private final StockTakeService stockTakeService;

    @PostMapping
    @RequirePermission(action = CatalogPermissions.STOCKTAKE_MANAGEMENT, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockTakeResponse>> createStockTake(
            @Valid @RequestBody StockTakeRequest request) {
        StockTakeResponse response = stockTakeService.createStockTake(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Tạo phiếu kiểm kê thành công"));
    }

    @PostMapping("/{id}/approve")
    @RequirePermission(action = CatalogPermissions.STOCKTAKE_MANAGEMENT, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockTakeResponse>> approveStockTake(@PathVariable String id) {
        StockTakeResponse response = stockTakeService.approveStockTake(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Duyệt phiếu kiểm kê thành công"));
    }

    @PostMapping("/{id}/post")
    @RequirePermission(action = CatalogPermissions.STOCKTAKE_MANAGEMENT, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockTakeResponse>> postStockTake(@PathVariable String id) {
        StockTakeResponse response = stockTakeService.postStockTake(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Ghi sổ điều chỉnh kiểm kê thành công"));
    }

    @PostMapping("/{id}/cancel")
    @RequirePermission(action = CatalogPermissions.STOCKTAKE_MANAGEMENT, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockTakeResponse>> cancelStockTake(@PathVariable String id) {
        StockTakeResponse response = stockTakeService.cancelStockTake(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Hủy phiếu kiểm kê thành công"));
    }

    @GetMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.STOCK_DOCUMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockTakeResponse>> getStockTakeById(@PathVariable String id) {
        StockTakeResponse response = stockTakeService.getStockTakeById(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy chi tiết phiếu kiểm kê thành công"));
    }

    @GetMapping
    @RequirePermission(action = CatalogPermissions.STOCK_DOCUMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<StockTakeResponse>>> getStockTakes(
            @RequestParam(required = false) String storeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = InventoryPageable.of(page, size);
        Page<StockTakeResponse> result = stockTakeService.getStockTakes(storeId, pageable);
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách phiếu kiểm kê thành công"));
    }
}
