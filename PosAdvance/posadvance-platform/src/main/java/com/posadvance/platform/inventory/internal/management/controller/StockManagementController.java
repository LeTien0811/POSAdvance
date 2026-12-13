package com.posadvance.platform.inventory.internal.management.controller;

import com.posadvance.platform.inventory.internal.inventory.service.InventoryPageable;

import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.inventory.internal.management.dto.StockDocumentType;
import com.posadvance.platform.inventory.internal.management.dto.UnifiedStockDocumentDetailDto;
import com.posadvance.platform.inventory.internal.management.dto.UnifiedStockDocumentDto;
import com.posadvance.platform.inventory.internal.management.service.StockManagementService;
import com.posadvance.platform.inventory.internal.stock.enums.StockTransferStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Controller phục vụ tra cứu chứng từ kho tập trung và điều chuyển liên chi nhánh (Stock Documents Hub).
 */
@RestController
@RequestMapping("/api/v1/stock-management")
@RequiredArgsConstructor
public class StockManagementController {

    private final StockManagementService stockManagementService;

    /**
     * 1. Tra cứu danh sách phiếu điều chuyển giữa các chi nhánh.
     */
    @GetMapping("/transfers")
    @RequirePermission(action = CatalogPermissions.STOCK_DOCUMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<UnifiedStockDocumentDto>>> getTransfers(
            @RequestParam(required = false) String fromStoreId,
            @RequestParam(required = false) String toStoreId,
            @RequestParam(required = false) StockTransferStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {

        Pageable pageable = InventoryPageable.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<UnifiedStockDocumentDto> result = stockManagementService.getTransfers(
                fromStoreId, toStoreId, status, pageable);

        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách điều chuyển kho thành công"));
    }

    /**
     * 2. Tra cứu bảng tổng hợp chứng từ kho hợp nhất (Receipts, Issues, Transfers, Adjustments).
     */
    @GetMapping("/documents")
    @RequirePermission(action = CatalogPermissions.STOCK_DOCUMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<Page<UnifiedStockDocumentDto>>> getUnifiedDocuments(
            @RequestParam(required = false) String storeId,
            @RequestParam(defaultValue = "ALL", required = false) StockDocumentType type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {

        Pageable pageable = InventoryPageable.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<UnifiedStockDocumentDto> result = stockManagementService.getUnifiedDocuments(
                storeId, type, pageable);

        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách chứng từ kho hợp nhất thành công"));
    }

    /**
     * 3. Lấy chi tiết chứng từ kho đã hydrat hóa thông tin sản phẩm và chi nhánh.
     */
    @GetMapping("/documents/{documentType}/{id}")
    @RequirePermission(action = CatalogPermissions.STOCK_DOCUMENT_HISTORY, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<UnifiedStockDocumentDetailDto>> getDocumentDetails(
            @PathVariable StockDocumentType documentType,
            @PathVariable String id) {

        UnifiedStockDocumentDetailDto result = stockManagementService.getDocumentDetails(documentType, id);
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy chi tiết chứng từ kho thành công"));
    }
}

