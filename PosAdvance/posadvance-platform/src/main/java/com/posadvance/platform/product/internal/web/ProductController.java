package com.posadvance.platform.product.internal.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.api.dto.ProductCreateRequest;
import com.posadvance.platform.product.api.dto.ProductUpdateRequest;
import com.posadvance.platform.product.internal.customer.CustomerProductService;
import com.posadvance.platform.product.internal.customer.CustomerProductService.AdoptRequest;
import com.posadvance.platform.product.internal.customer.CustomerProductService.PagedProducts;
import com.posadvance.platform.product.internal.customer.CustomerProductService.ProductDetailView;
import com.posadvance.platform.product.internal.customer.CustomerProductService.ProductView;
import com.posadvance.platform.product.internal.customer.CustomerProductService.StatusRequest;
import com.posadvance.platform.product.internal.customer.CustomerProductService.StatusResult;
import com.posadvance.platform.product.internal.customer.CustomerProductService.TemplateView;
import com.posadvance.platform.product.internal.service.ProductCapabilityService;
import com.posadvance.platform.product.internal.service.ProductManagementService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * HTTP Customer Product (Dot 3B Commit 2c, muc 5.4): danh sach loc
 * truoc phan trang tim literal locate(), chi tiet, tao moi, adopt
 * mot buoc POST /adopt, PUT, PATCH /status, thu vien mau
 * GET /templates doc tu products.initial_product=true ACTIVE.
 * WorkingContext cua tab qua header X-Context-Type/Id; ma quyen
 * PRODUCT_READ/MANAGE song song legacy PRODUCT_CATALOG/MANAGEMENT.
 * Route cu /templates/{id}/adopt va /{id}/inactive giu tuong thich
 * FE hien huu, cung di qua CustomerProductService.
 */
@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class ProductController {

    private final CustomerProductService customerProducts;
    private final ProductCapabilityService productCapabilityService;

    @GetMapping("/capabilities")
    @RequirePermission(action = "PRODUCT_READ,PRODUCT_CATALOG,PRODUCT_MANAGEMENT,PRODUCT_MANAGE", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<ProductCapabilityService.ProductKindCapability>> capabilities() {
        return ResponseEntity.ok(
                ApiResponse.ok(productCapabilityService.resolveForCurrentMerchant()));
    }

    @GetMapping
    @RequirePermission(action = "PRODUCT_READ,PRODUCT_CATALOG,PRODUCT_MANAGEMENT,PRODUCT_MANAGE", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<PagedProducts>> list(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String productKind,
            @RequestParam(required = false) String merchantId,
            @RequestParam(required = false) String storeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.ok(customerProducts.list(
                contextType, contextId, keyword, categoryId, status, productKind,
                merchantId, storeId, page, size)));
    }

    @GetMapping("/templates")
    @RequirePermission(action = "PRODUCT_READ,PRODUCT_CATALOG,PRODUCT_MANAGEMENT,PRODUCT_MANAGE,PRODUCT_ADOPTION", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<List<TemplateView>>> listTemplates(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String businessActivityCode) {
        return ResponseEntity.ok(ApiResponse.ok(customerProducts.templates(
                contextType, contextId, keyword, businessActivityCode)));
    }

    @GetMapping("/{productId}")
    @RequirePermission(action = "PRODUCT_READ,PRODUCT_CATALOG,PRODUCT_MANAGEMENT,PRODUCT_MANAGE", resourceType = "PRODUCT", resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<ProductDetailView>> detail(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String productId,
            @RequestParam(required = false) String merchantId) {
        return ResponseEntity.ok(ApiResponse.ok(customerProducts.detail(
                contextType, contextId, productId, merchantId)));
    }

    @PostMapping
    @RequirePermission(action = "PRODUCT_CREATE,PRODUCT_MANAGEMENT,PRODUCT_MANAGE", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<ProductView>> create(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @Valid @RequestBody ProductCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(
                customerProducts.create(contextType, contextId, request), "Created"));
    }

    /** Adopt mau mot buoc (muc 5.4). */
    @PostMapping("/adopt")
    @RequirePermission(action = "PRODUCT_ADOPTION,PRODUCT_MANAGEMENT,PRODUCT_MANAGE", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<ProductView>> adopt(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestBody AdoptRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(
                customerProducts.adopt(contextType, contextId, request), "Adopted"));
    }

    /** Route adopt cu cua FE hien huu, map sang adopt mot buoc. */
    @PostMapping("/templates/{templateId}/adopt")
    @RequirePermission(action = "PRODUCT_ADOPTION,PRODUCT_MANAGEMENT,PRODUCT_MANAGE", resourceType = "PRODUCT", resourceIdParam = "templateId")
    public ResponseEntity<ApiResponse<ProductView>> adoptTemplate(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String templateId,
            @RequestBody ProductManagementService.AdoptTemplateCommand request) {
        AdoptRequest adopt = new AdoptRequest(templateId, null, null, null,
                request.sku(), request.barcode(), request.categoryId(),
                request.unitCode(), request.unitCode(), null,
                request.vatClassification() == null
                        ? null : request.vatClassification().name(),
                request.productKind() == null ? null : request.productKind().name(),
                request.trackInventory(), null, null, null,
                request.initialPrice(),
                request.priceTaxBasis() == null
                        ? null : request.priceTaxBasis().name(),
                request.currencyCode(), null);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(
                customerProducts.adopt(contextType, contextId, adopt), "Adopted"));
    }

    @PutMapping("/{productId}")
    @RequirePermission(action = "PRODUCT_MANAGEMENT,PRODUCT_MANAGE", resourceType = "PRODUCT", resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<ProductView>> update(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String productId,
            @Valid @RequestBody ProductUpdateRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(customerProducts.update(
                contextType, contextId, productId, request)));
    }

    @PatchMapping("/{productId}/status")
    @RequirePermission(action = "PRODUCT_MANAGEMENT,PRODUCT_MANAGE", resourceType = "PRODUCT", resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<StatusResult>> changeStatus(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String productId,
            @RequestBody StatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(customerProducts.changeStatus(
                contextType, contextId, productId, request)));
    }

    /** Alias cu: ngung hoat dong, expectedVersion lay tu body neu co. */
    @PatchMapping("/{productId}/inactive")
    @RequirePermission(action = "PRODUCT_MANAGEMENT,PRODUCT_MANAGE", resourceType = "PRODUCT", resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<StatusResult>> deactivate(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String productId,
            @RequestBody(required = false) StatusRequest request) {
        StatusRequest effective = new StatusRequest("INACTIVE",
                request == null ? null : request.expectedVersion(),
                request == null ? null : request.reason());
        return ResponseEntity.ok(ApiResponse.ok(customerProducts.changeStatus(
                contextType, contextId, productId, effective)));
    }
}
