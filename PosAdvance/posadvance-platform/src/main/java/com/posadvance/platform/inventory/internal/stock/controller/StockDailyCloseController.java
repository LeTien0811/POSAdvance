package com.posadvance.platform.inventory.internal.stock.controller;

import com.posadvance.platform.inventory.internal.inventory.service.InventoryPageable;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockDailyCloseRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockDailyCloseResponse;
import com.posadvance.platform.inventory.internal.stock.service.StockDailyCloseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/stock-daily-closes")
@RequiredArgsConstructor
public class StockDailyCloseController {

    private final StockDailyCloseService dailyCloseService;

    @PostMapping
    @RequirePermission(action = CatalogPermissions.INVENTORY_ADJUST, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockDailyCloseResponse>> createOrGetDraftClose(
            @Valid @RequestBody StockDailyCloseRequest request) {
        StockDailyCloseResponse response = dailyCloseService.createOrGetDraftClose(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Khởi tạo biên bản chốt sổ bán hàng thành công"));
    }

    @PostMapping("/{id}/post")
    @RequirePermission(action = CatalogPermissions.INVENTORY_ADJUST, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockDailyCloseResponse>> postDailyClose(@PathVariable String id) {
        StockDailyCloseResponse response = dailyCloseService.postDailyClose(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Xác nhận chốt sổ bán hàng thành công"));
    }

    @GetMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.STOCK_DOCUMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockDailyCloseResponse>> getDailyCloseById(@PathVariable String id) {
        StockDailyCloseResponse response = dailyCloseService.getDailyCloseById(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy chi tiết biên bản chốt sổ thành công"));
    }

    @GetMapping
    @RequirePermission(action = CatalogPermissions.STOCK_DOCUMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<StockDailyCloseResponse>>> getDailyCloses(
            @RequestParam(required = false) String storeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = InventoryPageable.of(page, size);
        Page<StockDailyCloseResponse> result = dailyCloseService.getDailyCloses(storeId, pageable);
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách biên bản chốt sổ thành công"));
    }
}
