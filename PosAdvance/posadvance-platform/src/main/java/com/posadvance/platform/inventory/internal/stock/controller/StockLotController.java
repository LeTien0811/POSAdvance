package com.posadvance.platform.inventory.internal.stock.controller;

import com.posadvance.platform.catalog.api.CatalogPermissions;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.inventory.api.dto.LotAllocationResultDto;
import com.posadvance.platform.inventory.internal.stock.dto.request.SmartPickingRequest;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockLotRequest;
import com.posadvance.platform.inventory.internal.stock.dto.request.StoreLotPriorityRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockLotResponse;
import com.posadvance.platform.inventory.internal.stock.dto.response.StoreLotPriorityResponse;
import com.posadvance.platform.inventory.internal.stock.service.SmartPickingService;
import com.posadvance.platform.inventory.internal.stock.service.StockLotService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory/lots")
@RequiredArgsConstructor
public class StockLotController {

    private final StockLotService lotService;
    private final SmartPickingService smartPickingService;
    private final CurrentActorContextProvider actorContextProvider;

    @PostMapping
    @RequirePermission(action = CatalogPermissions.INVENTORY_LOT_MANAGEMENT, resourceType = "LOT")
    public ResponseEntity<ApiResponse<StockLotResponse>> createLot(@Valid @RequestBody StockLotRequest request) {
        StockLotResponse response = lotService.createLot(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Khởi tạo lô hàng thành công"));
    }

    @PostMapping("/allocate-smart")
    @RequirePermission(action = CatalogPermissions.INVENTORY_LOT_MANAGEMENT, resourceType = "LOT")
    public ResponseEntity<ApiResponse<List<LotAllocationResultDto>>> allocateSmart(
            @Valid @RequestBody SmartPickingRequest request) {
        throw new com.posadvance.platform.common.exception.BusinessException(
                "DIRECT_ALLOCATION_DISABLED: Phân bổ lô bắt buộc phải thông qua điều phối checkout đơn hàng. Sử dụng POST /api/v1/inventory/lots/preview-allocation cho nhu cầu xem trước/mô phỏng.",
                HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @PostMapping("/preview-allocation")
    @RequirePermission(action = CatalogPermissions.INVENTORY_LOT_MANAGEMENT, resourceType = "LOT")
    public ResponseEntity<ApiResponse<com.posadvance.platform.inventory.internal.stock.dto.response.LotAllocationPreviewResponse>> previewAllocation(
            @Valid @RequestBody SmartPickingRequest request) {
        var actor = actorContextProvider.current();
        var preview = smartPickingService.previewAllocation(
                actor.merchantId(),
                request.getStoreId(),
                request.getMerchantProductId(),
                request.getRequestedQty(),
                request.getPolicy()
        );
        return ResponseEntity.ok(ApiResponse.ok(preview, "Mô phỏng phân bổ lô hàng thành công"));
    }

    @PatchMapping("/{lotId}/status")
    @RequirePermission(action = CatalogPermissions.INVENTORY_LOT_MANAGEMENT, resourceType = "LOT")
    public ResponseEntity<ApiResponse<StockLotResponse>> updateStatus(
            @PathVariable String lotId,
            @RequestParam String status) {
        StockLotResponse response = lotService.updateLotStatus(lotId, status);
        return ResponseEntity.ok(ApiResponse.ok(response, "Cập nhật trạng thái lô hàng thành công"));
    }

    @GetMapping
    @RequirePermission(action = CatalogPermissions.INVENTORY_LOT_MANAGEMENT, resourceType = "LOT")
    public ResponseEntity<ApiResponse<List<StockLotResponse>>> listLots(
            @RequestParam String storeId,
            @RequestParam String merchantProductId) {
        List<StockLotResponse> list = lotService.listLots(storeId, merchantProductId);
        return ResponseEntity.ok(ApiResponse.ok(list, "Lấy danh sách lô hàng thành công"));
    }

    @PostMapping("/priorities")
    @RequirePermission(action = CatalogPermissions.INVENTORY_LOT_MANAGEMENT, resourceType = "LOT")
    public ResponseEntity<ApiResponse<StoreLotPriorityResponse>> setPriority(
            @Valid @RequestBody StoreLotPriorityRequest request) {
        StoreLotPriorityResponse response = lotService.setLotPriority(request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Cấu hình ưu tiên lô hàng thành công"));
    }

    @GetMapping("/priorities")
    @RequirePermission(action = CatalogPermissions.INVENTORY_LOT_MANAGEMENT, resourceType = "LOT")
    public ResponseEntity<ApiResponse<List<StoreLotPriorityResponse>>> listPriorities(
            @RequestParam String storeId,
            @RequestParam String merchantProductId) {
        List<StoreLotPriorityResponse> list = lotService.listPriorities(storeId, merchantProductId);
        return ResponseEntity.ok(ApiResponse.ok(list, "Lấy danh sách ưu tiên lô hàng thành công"));
    }

    @GetMapping("/expiry-report")
    @RequirePermission(action = CatalogPermissions.INVENTORY_LOT_MANAGEMENT, resourceType = "LOT")
    public ResponseEntity<ApiResponse<List<StockLotResponse>>> getExpiryReport(
            @RequestParam String storeId,
            @RequestParam(defaultValue = "30") int days) {
        List<StockLotResponse> report = lotService.getExpiryReport(storeId, days);
        return ResponseEntity.ok(ApiResponse.ok(report, "Báo cáo lô hàng sắp hết hạn"));
    }

    @GetMapping("/reconciliation")
    @RequirePermission(action = CatalogPermissions.INVENTORY_LOT_MANAGEMENT, resourceType = "LOT")
    public ResponseEntity<ApiResponse<java.util.Map<String, Object>>> getLotReconciliation(
            @RequestParam String storeId,
            @RequestParam(required = false) String merchantProductId) {
        java.util.Map<String, Object> result = lotService.getLotReconciliation(storeId, merchantProductId);
        return ResponseEntity.ok(ApiResponse.ok(result, "Đối soát cân bằng giữa Lô hàng và Tồn kho tổng"));
    }
}
