package com.posadvance.platform.inventory.internal.stock.controller;

import com.posadvance.platform.inventory.internal.inventory.service.InventoryPageable;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockTransferReceiveRequest;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockTransferRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockTransferResponse;
import com.posadvance.platform.inventory.internal.stock.service.StockTransferService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/stock-transfers")
@RequiredArgsConstructor
public class StockTransferController {

    private final StockTransferService transferService;

    @PostMapping
    public ResponseEntity<ApiResponse<StockTransferResponse>> createTransfer(
            @Valid @RequestBody StockTransferRequest request) {
        StockTransferResponse response = transferService.createTransfer(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Tạo phiếu điều chuyển thành công"));
    }

    @PostMapping("/{id}/dispatch")
    public ResponseEntity<ApiResponse<StockTransferResponse>> dispatchTransfer(@PathVariable String id) {
        StockTransferResponse response = transferService.dispatchTransfer(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Xuất kho điều chuyển thành công"));
    }

    @PostMapping("/{id}/receive")
    public ResponseEntity<ApiResponse<StockTransferResponse>> receiveTransfer(
            @PathVariable String id,
            @Valid @RequestBody(required = false) StockTransferReceiveRequest request) {
        StockTransferResponse response = transferService.receiveTransfer(id, request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Nhận hàng điều chuyển thành công"));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<StockTransferResponse>> cancelTransfer(@PathVariable String id) {
        StockTransferResponse response = transferService.cancelTransfer(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Hủy phiếu điều chuyển thành công"));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<StockTransferResponse>> getTransferById(@PathVariable String id) {
        StockTransferResponse response = transferService.getTransferById(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Lấy chi tiết phiếu điều chuyển thành công"));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<Page<StockTransferResponse>>> getTransfers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = InventoryPageable.of(page, size);
        Page<StockTransferResponse> result = transferService.getTransfers(pageable);
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách phiếu điều chuyển thành công"));
    }
}
