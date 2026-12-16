package com.posadvance.platform.product.internal.uom;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.api.UnitOfMeasureApi.ProductUnitConversionDto;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureService.UpsertProductConversionCommand;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * API đọc danh mục đơn vị chuẩn và cấu hình quy đổi đơn vị bán theo sản phẩm cho Merchant Portal.
 * Mọi endpoint đều đi qua @RequirePermission (canonical Authorization + Shift Gate).
 * Merchant chỉ đọc danh mục chuẩn SYSTEM, không được tạo/sửa/xóa unit hệ thống.
 */
@RestController
@RequiredArgsConstructor
public class MerchantUnitController {

    private final UnitOfMeasureService service;

    /** Đọc danh mục đơn vị tính chuẩn SYSTEM (ACTIVE cho tạo mới, includeInactive=true cho lịch sử). */
    @GetMapping("/api/v1/units")
    @RequirePermission(action = "PRODUCT_CATALOG,PRODUCT_MANAGEMENT,POS_OPERATION,PRICE_CATALOG", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<List<UnitDto>>> listCanonicalUnits(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String unitGroup,
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return ResponseEntity.ok(ApiResponse.ok(service.listForMerchant(keyword, unitGroup, includeInactive)));
    }

    /** Danh sách sản phẩm của Merchant có đơn vị legacy chưa khớp danh mục chuẩn (phục vụ chuẩn hóa thủ công). */
    @GetMapping("/api/v1/products/legacy-units")
    @RequirePermission(action = "PRODUCT_CATALOG,PRODUCT_MANAGEMENT", resourceType = "PRODUCT")
    public ResponseEntity<ApiResponse<List<UnitOfMeasureStore.LegacyUnmappedProductUnit>>> listLegacyUnits() {
        return ResponseEntity.ok(ApiResponse.ok(service.listLegacyUnmappedProducts()));
    }

    /** Lấy danh sách quy đổi đơn vị bán của một sản phẩm thuộc Merchant. */
    @GetMapping("/api/v1/products/{productId}/units")
    @RequirePermission(action = "PRODUCT_CATALOG,PRODUCT_MANAGEMENT,POS_OPERATION,PRICE_CATALOG",
            resourceType = "PRODUCT", resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<List<ProductUnitConversionDto>>> listProductConversions(
            @PathVariable String productId,
            @RequestParam(defaultValue = "false") boolean activeOnly) {
        return ResponseEntity.ok(ApiResponse.ok(service.listProductConversions(productId, activeOnly)));
    }

    /** Tạo quy đổi đơn vị bán mới cho sản phẩm thuộc Merchant. */
    @PostMapping("/api/v1/products/{productId}/units")
    @RequirePermission(action = "PRODUCT_MANAGEMENT", resourceType = "PRODUCT", resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<ProductUnitConversionDto>> createProductConversion(
            @PathVariable String productId,
            @Valid @RequestBody UpsertProductConversionCommand request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(service.createProductConversion(productId, request), "Created"));
    }

    /** Cập nhật tỷ lệ quy đổi hoặc trạng thái ACTIVE/INACTIVE của đơn vị bán. */
    @PutMapping("/api/v1/products/{productId}/units/{conversionId}")
    @RequirePermission(action = "PRODUCT_MANAGEMENT", resourceType = "PRODUCT", resourceIdParam = "productId")
    public ResponseEntity<ApiResponse<ProductUnitConversionDto>> updateProductConversion(
            @PathVariable String productId,
            @PathVariable UUID conversionId,
            @Valid @RequestBody UpsertProductConversionCommand request) {
        return ResponseEntity.ok(ApiResponse.ok(
                service.updateProductConversion(productId, conversionId, request)));
    }
}
