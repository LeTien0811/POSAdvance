package com.posadvance.platform.inventory.internal.stock.controller;

import com.posadvance.platform.inventory.internal.inventory.service.InventoryPageable;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockReceiptRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockReceiptResponse;
import com.posadvance.platform.inventory.internal.stock.service.StockReceiptService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/stock-receipts")
@RequiredArgsConstructor
public class StockReceiptController {

    private final StockReceiptService receiptService;

    @PostMapping
    @RequirePermission(action = CatalogPermissions.STOCK_RECEIPT_MANAGEMENT, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockReceiptResponse>> createReceipt(
            @Valid @RequestBody StockReceiptRequest request) {
        StockReceiptResponse response = receiptService.createReceipt(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Tạo phiếu nhập kho thành công"));
    }

    @PostMapping("/{id}/post")
    @RequirePermission(action = CatalogPermissions.STOCK_RECEIPT_MANAGEMENT, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockReceiptResponse>> postReceipt(@PathVariable String id) {
        StockReceiptResponse response = receiptService.postReceipt(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Ghi sổ phiếu nhập kho thành công"));
    }

    @PostMapping("/{id}/cancel")
    @RequirePermission(action = CatalogPermissions.STOCK_RECEIPT_MANAGEMENT, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockReceiptResponse>> cancelReceipt(@PathVariable String id) {
        StockReceiptResponse response = receiptService.cancelReceipt(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Hủy phiếu nhập kho thành công"));
    }

    @GetMapping("/{id}")
    @RequirePermission(action = CatalogPermissions.STOCK_DOCUMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockReceiptResponse>> getReceiptById(@PathVariable String id) {
        StockReceiptResponse response = receiptService.getReceiptById(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy chi tiết phiếu nhập kho thành công"));
    }

    @GetMapping("/by-number")
    @RequirePermission(action = CatalogPermissions.STOCK_DOCUMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<StockReceiptResponse>> getReceiptByNumber(
            @RequestParam @jakarta.validation.constraints.NotBlank String storeId,
            @RequestParam @jakarta.validation.constraints.NotBlank String receiptNo) {
        return ResponseEntity.ok(ApiResponse.ok(receiptService.getReceiptByNumber(storeId, receiptNo),
                "Lấy thông tin phiếu nhập kho thành công"));
    }

    @GetMapping
    @RequirePermission(action = CatalogPermissions.STOCK_DOCUMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<StockReceiptResponse>>> getReceipts(
            @RequestParam(required = false) String storeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = InventoryPageable.of(page, size);
        Page<StockReceiptResponse> result = receiptService.getReceipts(storeId, pageable);
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách phiếu nhập kho thành công"));
    }
}
