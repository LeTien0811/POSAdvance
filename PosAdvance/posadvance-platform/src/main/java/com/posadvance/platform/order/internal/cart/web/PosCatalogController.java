package com.posadvance.platform.order.internal.cart.web;

import com.posadvance.platform.order.api.pos.PosCatalogContracts.Page;
import com.posadvance.platform.order.api.pos.PosCatalogContracts.ScanResult;
import com.posadvance.platform.order.internal.cart.PosCatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * POS catalog/lookup (Đợt 6, 6A-3). Chỉ đọc; quyền POS_OPERATION,
 * WorkingContext và tenant được cưỡng chế ở service qua CartAccess,
 * Chuỗi Kinh Doanh không nhận từ client.
 */
@RestController
@RequestMapping("/api/v1/pos/catalog")
@RequiredArgsConstructor
class PosCatalogController {

    private final PosCatalogService service;

    @GetMapping
    Page search(
            @RequestParam String storeId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String categoryId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return service.search(storeId, keyword, categoryId, page, size);
    }

    @GetMapping("/scan")
    ScanResult scan(
            @RequestParam String storeId,
            @RequestParam String code) {
        return service.scan(storeId, code);
    }
}
