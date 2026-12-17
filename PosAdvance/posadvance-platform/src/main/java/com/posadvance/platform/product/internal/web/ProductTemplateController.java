package com.posadvance.platform.product.internal.web;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.api.AtomicProductCreateApi;
import com.posadvance.platform.product.api.dto.AdoptProductTemplateRequest;
import com.posadvance.platform.product.api.dto.ProductMutationResponse;
import com.posadvance.platform.product.api.dto.ProductTemplateDto;
import com.posadvance.platform.product.internal.service.ProductTemplateService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Catalog mẫu sản phẩm seed (WP-04). Đường dẫn riêng /product-templates để
 * không đụng /products/templates (template SYSTEM trong bảng products).
 * Quyền theo cùng pattern ProductController; Merchant suy từ WorkingContext
 * trong AtomicProductCreateApi, client không truyền merchantId.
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

    @PostMapping("/{templateId}/adopt")
    @RequirePermission(action = "PRODUCT_ADOPTION,PRODUCT_MANAGEMENT", resourceType = "PRODUCT",
            resourceIdParam = "templateId")
    public ResponseEntity<ApiResponse<ProductMutationResponse>> adopt(
            @PathVariable String templateId,
            @Valid @RequestBody AdoptProductTemplateRequest request) {
        AtomicProductCreateApi.Result result = service.adopt(templateId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(
                        ProductMutationResponse.created(result.productId(), result.categoryId(), result.status()),
                        "Adopted"));
    }
}
