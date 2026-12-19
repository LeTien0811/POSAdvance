package com.posadvance.platform.product.internal.web;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.api.dto.ProductTemplateDto;
import com.posadvance.platform.product.internal.service.ProductTemplateService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Duong doc tuong thich cu GET /api/v1/product-templates (Dot 3B
 * Commit 5, DEC-PROD-01): hai he mau da hop nhat ve mot bang
 * products (initial_product = true), thu vien mau chinh thuc la
 * GET /api/v1/products/templates va nhan mau mot buoc la
 * POST /api/v1/products/adopt.
 *
 * Endpoint ghi cu POST /api/v1/product-templates/{templateId}/adopt
 * da go o Commit 5 sau audit caller: FE Merchant Portal khong con
 * caller (merchant-products dung /products/templates +
 * /products/adopt, spec khoa khong chua duong cu), test caller da
 * cap nhat theo. Chi giu duong doc nay cho tich hop ngoai con doc
 * danh sach mau; du lieu doc tu mo hinh mot bang (khong doc bang
 * product_templates cu nua de tranh mau stale sau hop nhat).
 * Go han duong doc + DROP bang/cot cu o commit don sau Owner UAT
 * sach luong moi (quyet dinh 7), khong drop trong Dot 3B.
 */
@RestController
@RequestMapping("/api/v1/product-templates")
@RequiredArgsConstructor
public class ProductTemplateController {
    private final ProductTemplateService service;

    @GetMapping
    @RequirePermission(action = "PRODUCT_ADOPTION,PRODUCT_MANAGEMENT,PRODUCT_CATALOG,PRODUCT_READ", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<List<ProductTemplateDto>>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String businessActivityCode,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.ok(service.listPublished(keyword, categoryId, businessActivityCode, page, size)));
    }
}
