package com.posadvance.platform.inventory.internal.stock.controller;

import com.posadvance.platform.inventory.internal.inventory.service.InventoryPageable;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockIssueRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockIssueResponse;
import com.posadvance.platform.inventory.internal.stock.service.StockIssueService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/stock-issues")
@RequiredArgsConstructor
public class StockIssueController {

    private final StockIssueService issueService;

    @PostMapping
    @RequirePermission(action = CatalogPermissions.STOCK_ISSUE_MANAGEMENT, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockIssueResponse>> createIssueVoucher(
            @Valid @RequestBody StockIssueRequest request) {
        StockIssueResponse response = issueService.createIssueVoucher(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Tạo phiếu xuất kho thành công"));
    }

    @PostMapping("/{id}/post")
    @RequirePermission(action = CatalogPermissions.STOCK_ISSUE_MANAGEMENT, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockIssueResponse>> postIssueVoucher(@PathVariable String id) {
        StockIssueResponse response = issueService.postIssueVoucher(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Ghi sổ phiếu xuất kho thành công"));
    }

    @PostMapping("/{id}/cancel")
    @RequirePermission(action = CatalogPermissions.STOCK_ISSUE_MANAGEMENT, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockIssueResponse>> cancelIssueVoucher(@PathVariable String id) {
        StockIssueResponse response = issueService.cancelIssueVoucher(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Hủy phiếu xuất kho thành công"));
    }

    @GetMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.STOCK_DOCUMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockIssueResponse>> getVoucherById(@PathVariable String id) {
        StockIssueResponse response = issueService.getVoucherById(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy chi tiết phiếu xuất kho thành công"));
    }

    @GetMapping
    @RequirePermission(action = CatalogPermissions.STOCK_DOCUMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<StockIssueResponse>>> getVouchers(
            @RequestParam(required = false) String storeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = InventoryPageable.of(page, size);
        Page<StockIssueResponse> result = issueService.getVouchers(storeId, pageable);
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách phiếu xuất kho thành công"));
    }
}
