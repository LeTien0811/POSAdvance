package com.posadvance.platform.product.internal.web;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.api.AtomicProductCreateApi;
import com.posadvance.platform.product.api.ProductWriteApi;
import com.posadvance.platform.product.api.dto.ProductCreateRequest;
import com.posadvance.platform.product.api.dto.ProductMutationResponse;
import com.posadvance.platform.product.api.dto.ProductUpdateRequest;
import com.posadvance.platform.product.api.dto.UpdateProductRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP contract mutation Product cho Merchant Portal (REMAINING_CONTRACTS
 * mục 1). Tạo đi qua AtomicProductCreateApi (Product + đúng một Category
 * + giá khởi tạo + VAT trong một transaction, DEC-07); sửa/ngừng hoạt
 * động đi qua ProductWriteApi. ProductWriteApi.createProduct cố ý không
 * công bố qua HTTP vì tạo Product mồ côi không Category/giá/assignment.
 *
 * <p>Merchant không nhận từ client: DTO không có merchantId/storeId,
 * tầng service suy Merchant từ WorkingContext của actor đã xác minh và
 * fail-closed khi thiếu ngữ cảnh hoặc Product ngoài phạm vi
 * (PRODUCT_NOT_FOUND, không lộ existence của tenant khác). Quyền
 * PRODUCT_MANAGEMENT theo SSOT frontend permissions.ts và ví dụ trong
 * RequirePermission; thiếu grant thì aspect fail-closed. Lỗi nghiệp vụ
 * BusinessException và lỗi validation đi qua GlobalExceptionHandler
 * (BAD_REQ_001/VAL_001) như các controller hiện hữu.</p>
 */
@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class ProductController {

    private final AtomicProductCreateApi atomicProductCreateApi;
    private final ProductWriteApi productWriteApi;

    /** Tạo Product nguyên tử trong phạm vi Merchant của actor. */
    @PostMapping
    @RequirePermission(action = "PRODUCT_MANAGEMENT", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<ProductMutationResponse>> create(
            @Valid @RequestBody ProductCreateRequest request) {
        AtomicProductCreateApi.Result result = atomicProductCreateApi.create(
                new AtomicProductCreateApi.Command(
                        request.name(), request.description(), request.sku(), request.barcode(),
                        request.unitCode(), request.categoryId(),
                        request.trackInventory() == null || request.trackInventory(),
                        request.vatClassification(), request.initialPrice(),
                        request.priceTaxBasis(), request.currencyCode()));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(
                        ProductMutationResponse.created(result.productId(), result.categoryId(), result.status()),
                        "Created"));
    }

    /** Sửa trường ProductWriteApi ghi được; Product phải thuộc Merchant của actor. */
    @PutMapping("/{productId}")
    @RequirePermission(action = "PRODUCT_MANAGEMENT", resourceType = "PRODUCT",
            resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<ProductMutationResponse>> update(
            @PathVariable String productId,
            @Valid @RequestBody ProductUpdateRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(ProductMutationResponse.fromSummary(
                productWriteApi.updateProduct(productId, new UpdateProductRequest(
                        request.name(), request.description(), request.sku(), request.barcode(),
                        request.unitCode(), request.status())))));
    }

    /**
     * Ngừng hoạt động Product (không hard-delete: Product có lịch sử
     * tồn/bán phải giữ lại). Cùng quy ước PATCH /inactive của Category.
     */
    @PatchMapping("/{productId}/inactive")
    @RequirePermission(action = "PRODUCT_MANAGEMENT", resourceType = "PRODUCT",
            resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<ProductMutationResponse>> deactivate(
            @PathVariable String productId) {
        productWriteApi.inActiveProduct(productId);
        return ResponseEntity.ok(ApiResponse.ok(
                ProductMutationResponse.statusChanged(productId, "INACTIVE")));
    }
}
