package com.posadvance.platform.inventory.internal.inventory.controller;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.inventory.internal.inventory.dto.request.InventoryReportQueryRequest;
import com.posadvance.platform.inventory.internal.inventory.dto.response.InventoryReportItemResponse;
import com.posadvance.platform.inventory.internal.inventory.service.InventoryReportService;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.security.RequirePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/catalog/inventory")
@RequiredArgsConstructor
public class InventoryReportController {

    private final InventoryReportService reportService;

    @GetMapping("/reports/stock")
    @RequirePermission(action = CatalogPermissions.INVENTORY_REPORT, resourceType = "INVENTORY")
    public ResponseEntity<ApiResponse<List<InventoryReportItemResponse>>> getStockReport(
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String productId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime toDate) {

        InventoryReportQueryRequest request = InventoryReportQueryRequest.builder()
                .storeId(storeId)
                .merchantProductId(productId)
                .fromDate(fromDate)
                .toDate(toDate)
                .build();

        List<InventoryReportItemResponse> report = reportService.generateReport(request);
        return ResponseEntity.ok(ApiResponse.ok(report, "Xuất báo cáo nhập - xuất - tồn thành công"));
    }
}
