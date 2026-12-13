package com.posadvance.platform.inventory.internal.inventory.controller;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleRevertRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/catalog/inventory")
public class PosStockController {

    @PostMapping("/deduct-for-sale")
    public ResponseEntity<ApiResponse<PosSaleDeductResponse>> deductForSale(
            @Valid @RequestBody PosSaleDeductRequest request) {
        return directMutationDenied();
    }

    @PostMapping("/revert-sale")
    public ResponseEntity<ApiResponse<PosSaleDeductResponse>> revertSale(
            @Valid @RequestBody PosSaleRevertRequest request) {
        return directMutationDenied();
    }
    // Keep legacy routes discoverable, but never expose the trusted Inventory SPI to HTTP clients.
    // Order workflows own actor/Store authorization and lifecycle validation before invoking that SPI.
    private ResponseEntity<ApiResponse<PosSaleDeductResponse>> directMutationDenied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error(
                "Use authorized Order workflows for Inventory SALE mutations", "ORDER_WORKFLOW_REQUIRED"));
    }
}
