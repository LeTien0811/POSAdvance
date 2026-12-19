package com.posadvance.platform.product.internal.uom;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.api.UnitOfMeasureApi.ProductUnitConversionDto;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.CreateMerchantUnitCommand;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.PagedUnits;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.UpdateMerchantUnitCommand;
import com.posadvance.platform.product.internal.customer.CustomerProductService;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.UpsertProductConversionCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * API don vi tinh cho Merchant Portal. GET /api/v1/units tu Dot 3B
 * Commit 2a mo khoa merchant_units: tra findActiveSelectableUomsForMerchant
 * (SYSTEM ACTIVE + don vi rieng ACTIVE cua dung Chuoi trong
 * WorkingContext) cho dropdown Product/Multi-UOM. Dot 3A Commit 2a them quan
 * tri hai lop: GET /api/v1/units/manage + CRUD don vi rieng theo
 * WorkingContext (header X-Context-Type/Id cua tab). Ma quyen doc
 * cua /manage khop 1-1 menu/route guard FE uom-list:
 * UOM_READ/UOM_MANAGE song song legacy doc unit hien huu
 * PRODUCT_CATALOG/PRODUCT_MANAGEMENT/POS_OPERATION/PRICE_CATALOG.
 * Ghi chi MERCHANT context + UOM_MANAGE song song PRODUCT_MANAGEMENT;
 * GROUP/STORE ghi 403 o service.
 */
@RestController
@RequiredArgsConstructor
public class MerchantUnitController {

    private final UnitOfMeasureService service;
    private final CustomerProductService customerProducts;

    /** expectedVersion bat buoc (thieu 400, lech 409); version la alias cu. */
    public record ChangeStatusRequest(
            @NotBlank String status,
            Long version,
            Long expectedVersion,
            String reason) {

        Long requireExpectedVersion() {
            return expectedVersion != null ? expectedVersion : version;
        }
    }

    /**
     * Dropdown don vi chon duoc: SYSTEM ACTIVE + don vi rieng ACTIVE
     * cua dung Chuoi Kinh Doanh (header WorkingContext cua tab; GROUP
     * chua chon Chuoi con thi loc bang merchantId da validate thuoc
     * Group). includeInactive=true cho lich su hai lop cua dung Chuoi.
     */
    @GetMapping("/api/v1/units")
    @RequirePermission(action = "PRODUCT_CATALOG,PRODUCT_MANAGEMENT,POS_OPERATION,PRICE_CATALOG,UOM_READ,UOM_MANAGE", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<List<UnitDto>>> listCanonicalUnits(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String unitGroup,
            @RequestParam(required = false) String merchantId,
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return ResponseEntity.ok(ApiResponse.ok(service.listForMerchant(
                contextType, contextId, keyword, unitGroup, includeInactive, merchantId)));
    }

    /** Danh sach quan tri hai lop cho trang uom-list (phan trang Backend). */
    @GetMapping("/api/v1/units/manage")
    @RequirePermission(action = "UOM_READ,UOM_MANAGE,PRODUCT_CATALOG,PRODUCT_MANAGEMENT,POS_OPERATION,PRICE_CATALOG",
            resourceType = "UOM")
    public ResponseEntity<ApiResponse<PagedUnits>> listManage(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String unitGroup,
            @RequestParam(required = false) String merchantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(ApiResponse.ok(service.listForManage(
                contextType, contextId, source, status, keyword, unitGroup, merchantId,
                page, size)));
    }

    /** Tao don vi rieng cua Chuoi Kinh Doanh (cam SYS_, cam trung ma SYSTEM). */
    @PostMapping("/api/v1/units")
    @RequirePermission(action = "UOM_MANAGE,PRODUCT_MANAGEMENT", resourceType = "UOM")
    public ResponseEntity<ApiResponse<UnitDto>> createMerchantUnit(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @Valid @RequestBody CreateMerchantUnitCommand request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(
                service.createMerchantUnit(contextType, contextId, request), "Created"));
    }

    /** Sua don vi rieng; ma SYSTEM 403, ma Chuoi anh em 404. */
    @PutMapping("/api/v1/units/{code}")
    @RequirePermission(action = "UOM_MANAGE,PRODUCT_MANAGEMENT",
            resourceType = "UOM", resourceIdParam = "code")
    public ResponseEntity<ApiResponse<UnitDto>> updateMerchantUnit(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String code,
            @Valid @RequestBody UpdateMerchantUnitCommand request) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.updateMerchantUnit(contextType, contextId, code, request)));
    }

    /** Ngung/kich hoat don vi rieng; con phu thuoc thi 409 kem so luong. */
    @PatchMapping("/api/v1/units/{code}/status")
    @RequirePermission(action = "UOM_MANAGE,PRODUCT_MANAGEMENT",
            resourceType = "UOM", resourceIdParam = "code")
    public ResponseEntity<ApiResponse<UnitDto>> changeMerchantUnitStatus(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String code,
            @Valid @RequestBody ChangeStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(service.changeMerchantUnitStatus(
                contextType, contextId, code, request.status(),
                request.requireExpectedVersion(), request.reason())));
    }

    /** Danh sach san pham cua Merchant co don vi legacy chua khop danh muc chuan. */
    @GetMapping("/api/v1/products/legacy-units")
    @RequirePermission(action = "PRODUCT_CATALOG,PRODUCT_MANAGEMENT", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<List<UnitOfMeasureStore.LegacyUnmappedProductUnit>>> listLegacyUnits() {
        return ResponseEntity.ok(ApiResponse.ok(service.listLegacyUnmappedProducts()));
    }

    /**
     * Da don vi Muc 2 (Dot 3B Commit 2c): GET/POST /products/{id}/units,
     * PUT /products/{id}/units/{uomCode}, PATCH .../status. Ma tran
     * WorkingContext o CustomerProductService: He Thong/Diem chi doc,
     * Chuoi ghi san pham cua minh (anh em 404). PUT segment la UUID thi
     * giu contract conversion cu theo conversionId.
     */
    @GetMapping("/api/v1/products/{productId}/units")
    @RequirePermission(action = "PRODUCT_READ,PRODUCT_CATALOG,PRODUCT_MANAGEMENT,PRODUCT_MANAGE,POS_OPERATION,PRICE_CATALOG",
            resourceType = "PRODUCT", resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<List<ProductUnitConversionDto>>> listProductConversions(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String productId,
            @RequestParam(required = false) String merchantId,
            @RequestParam(defaultValue = "false") boolean activeOnly) {
        return ResponseEntity.ok(ApiResponse.ok(customerProducts.listUnits(
                contextType, contextId, productId, merchantId, activeOnly)));
    }

    @PostMapping("/api/v1/products/{productId}/units")
    @RequirePermission(action = "PRODUCT_MANAGEMENT,PRODUCT_MANAGE", resourceType = "PRODUCT", resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<ProductUnitConversionDto>> createProductConversion(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String productId,
            @RequestBody CustomerProductService.UnitRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(customerProducts.createUnit(
                        contextType, contextId, productId, request), "Created"));
    }

    @PutMapping("/api/v1/products/{productId}/units/{uomCode}")
    @RequirePermission(action = "PRODUCT_MANAGEMENT,PRODUCT_MANAGE", resourceType = "PRODUCT", resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<ProductUnitConversionDto>> updateProductConversion(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String productId,
            @PathVariable String uomCode,
            @RequestBody CustomerProductService.UnitRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(customerProducts.updateUnit(
                contextType, contextId, productId, uomCode, request)));
    }

    @PatchMapping("/api/v1/products/{productId}/units/{uomCode}/status")
    @RequirePermission(action = "PRODUCT_MANAGEMENT,PRODUCT_MANAGE", resourceType = "PRODUCT", resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<ProductUnitConversionDto>> changeProductUnitStatus(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String productId,
            @PathVariable String uomCode,
            @RequestBody CustomerProductService.UnitStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(customerProducts.changeUnitStatus(
                contextType, contextId, productId, uomCode, request)));
    }
}
