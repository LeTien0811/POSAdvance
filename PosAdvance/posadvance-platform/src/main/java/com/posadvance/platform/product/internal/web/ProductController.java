package com.posadvance.platform.product.internal.web;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.api.AtomicProductCreateApi;
import com.posadvance.platform.product.api.ProductWriteApi;
import com.posadvance.platform.product.api.dto.ProductCreateRequest;
import com.posadvance.platform.product.api.dto.ProductMutationResponse;
import com.posadvance.platform.product.api.dto.ProductUpdateRequest;
import com.posadvance.platform.product.api.dto.UpdateProductRequest;
import com.posadvance.platform.product.internal.service.ProductCapabilityService;
import com.posadvance.platform.product.internal.service.ProductManagementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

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

    @Autowired(required = false)
    private ProductCapabilityService productCapabilityService;

    @Autowired(required = false)
    private ProductManagementService productManagementService;

    /** Phân giải khả năng kinh doanh GOODS/SERVICE của Merchant từ Business Activity authoritative. */
    @GetMapping("/capabilities")
    @RequirePermission(action = "PRODUCT_READ,PRODUCT_CATALOG,PRODUCT_MANAGEMENT", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<ProductCapabilityService.ProductKindCapability>> capabilities() {
        return ResponseEntity.ok(ApiResponse.ok(productCapabilityService.resolveForCurrentMerchant()));
    }

    /** Danh sách Product quản trị kèm bộ lọc GOODS/SERVICE/UNCLASSIFIED, Category, Status, SKU/barcode. */
    @GetMapping
    @RequirePermission(action = "PRODUCT_READ,PRODUCT_CATALOG,PRODUCT_MANAGEMENT", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<ProductManagementService.PagedProducts>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String productKind,
            @RequestParam(required = false) String storeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.ok(
                productManagementService.searchProducts(keyword, categoryId, status, productKind, storeId, page, size)));
    }

    /** Chi tiết Product kèm quy đổi đơn vị và số liệu dependency trước khi chỉnh sửa. */
    @GetMapping("/{productId}")
    @RequirePermission(action = "PRODUCT_READ,PRODUCT_CATALOG,PRODUCT_MANAGEMENT", resourceType = "PRODUCT",
            resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<ProductManagementService.ProductDetailDto>> detail(
            @PathVariable String productId) {
        return ResponseEntity.ok(ApiResponse.ok(productManagementService.getProductDetail(productId)));
    }

    /** Danh sách sản phẩm mẫu SYSTEM khả dụng để tiếp nhận vào Merchant. */
    @GetMapping("/templates")
    @RequirePermission(action = "PRODUCT_ADOPTION,PRODUCT_MANAGEMENT,PRODUCT_CATALOG,PRODUCT_READ", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<List<ProductManagementService.SystemProductTemplateDto>>> listTemplates(
            @RequestParam(required = false) String keyword) {
        return ResponseEntity.ok(ApiResponse.ok(productManagementService.listSystemTemplates(keyword)));
    }

    /** Tiếp nhận sản phẩm mẫu SYSTEM sang Merchant trong một transaction nguyên tử. */
    @PostMapping("/templates/{templateId}/adopt")
    @RequirePermission(action = "PRODUCT_ADOPTION,PRODUCT_MANAGEMENT", resourceType = "PRODUCT",
            resourceIdParam = "templateId")
    public ResponseEntity<ApiResponse<ProductMutationResponse>> adoptTemplate(
            @PathVariable String templateId,
            @Valid @RequestBody ProductManagementService.AdoptTemplateCommand request) {
        AtomicProductCreateApi.Result result = productManagementService.adoptSystemTemplate(templateId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(
                        ProductMutationResponse.created(result.productId(), result.categoryId(), result.status()),
                        "Adopted"));
    }

    /** Tạo Product nguyên tử trong phạm vi Merchant của actor. */
    @PostMapping
    @RequirePermission(action = "PRODUCT_CREATE,PRODUCT_MANAGEMENT", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<ProductMutationResponse>> create(
            @Valid @RequestBody ProductCreateRequest request) {
        AtomicProductCreateApi.Result result = atomicProductCreateApi.create(
                new AtomicProductCreateApi.Command(
                        request.name(), request.description(), request.sku(), request.barcode(),
                        request.unitCode(), request.categoryId(),
                        request.trackInventory() == null
                                ? request.productKind() != com.posadvance.platform.product.api.enums.ProductKind.SERVICE
                                : request.trackInventory(),
                        request.vatClassification(), request.initialPrice(),
                        request.priceTaxBasis(), request.currencyCode(), request.productKind(),
                        request.productType()));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(
                        ProductMutationResponse.created(result.productId(), result.categoryId(), result.status()),
                        "Created"));
    }

    /** Sửa thông tin Product (và phân loại lịch sử nếu có); Product phải thuộc Merchant của actor. */
    @PutMapping("/{productId}")
    @RequirePermission(action = "PRODUCT_MANAGEMENT", resourceType = "PRODUCT",
            resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<ProductMutationResponse>> update(
            @PathVariable String productId,
            @Valid @RequestBody ProductUpdateRequest request) {
        if (productManagementService != null
                && (request.productKind() != null || request.trackInventory() != null
                        || request.productType() != null)) {
            var updated = productManagementService.updateProduct(productId,
                    new ProductManagementService.UpdateProductWithKindCommand(
                            request.name(), request.description(), request.sku(), request.barcode(),
                            request.unitCode(), request.status(), request.productKind(), request.trackInventory(),
                            request.productType()));
            return ResponseEntity.ok(ApiResponse.ok(new ProductMutationResponse(
                    updated.productId(), updated.categoryId(), updated.name(), updated.description(),
                    updated.sku(), updated.barcode(), updated.unitCode(), updated.status())));
        }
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
