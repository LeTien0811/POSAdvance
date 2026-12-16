package com.posadvance.platform.product.api;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Contract công khai cho Danh mục Đơn vị tính chuẩn (SYSTEM) và Quy đổi đơn vị bán theo Product (Merchant).
 * Các module Price, Order, Inventory chỉ phụ thuộc interface này thay vì product.internal.
 */
public interface UnitOfMeasureApi {

    record UnitDto(
            String code,
            String displayName,
            String symbol,
            String unitGroup,
            String status,
            int decimalPrecision,
            boolean allowFractional,
            String standardBaseCode,
            BigDecimal standardFactor,
            long version,
            OffsetDateTime updatedAt) {
    }

    record UnitDependencySummary(
            String code,
            long productBaseCount,
            long conversionCount,
            long orderItemCount,
            boolean inUse) {
    }

    record ProductUnitConversionDto(
            UUID id,
            String merchantId,
            String productId,
            String sellingUnitCode,
            String sellingUnitName,
            String sellingUnitSymbol,
            String sellingUnitGroup,
            int decimalPrecision,
            boolean allowFractional,
            String baseUnitCode,
            BigDecimal conversionFactor,
            String conversionSource,
            String status,
            long version,
            boolean referencedByOrders,
            OffsetDateTime updatedAt) {
    }

    record SellingUnitOptionDto(
            String unitCode,
            String displayName,
            String symbol,
            BigDecimal conversionFactor,
            boolean isBaseUnit,
            boolean allowFractional,
            int decimalPrecision,
            BigDecimal effectivePrice,
            String currencyCode,
            boolean priceConfigured,
            UUID conversionId,
            Long conversionVersion) {
    }

    record CheckoutUnitResolution(
            String baseUnitCode,
            String sellingUnitCode,
            BigDecimal sellingQuantity,
            BigDecimal conversionFactor,
            BigDecimal baseQuantity,
            boolean isBaseUnit,
            UUID conversionId,
            Long conversionVersion,
            BigDecimal explicitSellingUnitPrice,
            String explicitCurrencyCode) {
    }

    Optional<UnitDto> findUnit(String code);

    /** Kiểm tra unitCode phải thuộc danh mục SYSTEM đang ACTIVE khi tạo cấu hình mới. */
    UnitDto requireActiveCanonicalUnit(String code);

    /** Lấy danh sách lựa chọn đơn vị bán (base unit + conversions ACTIVE) kèm giá tường minh nếu có. */
    List<SellingUnitOptionDto> listSellingUnitOptions(
            String merchantId, String storeId, String productId,
            String baseUnitCode, BigDecimal baseEffectivePrice, String baseCurrencyCode);

    /** Tải hàng loạt options cho danh sách sản phẩm POS Catalog nhằm tránh N+1 query. */
    Map<String, List<SellingUnitOptionDto>> listSellingUnitOptionsBatch(
            String merchantId, String storeId, Map<String, BaseUnitPriceInput> products);

    record BaseUnitPriceInput(String baseUnitCode, BigDecimal baseEffectivePrice, String baseCurrencyCode) {
    }

    /**
     * Phân giải đơn vị bán tại Checkout phía Backend (tuyệt đối không tin factor từ client).
     * Kiểm tra precision, allowFractional, conversion ACTIVE, tính baseQuantity bằng BigDecimal
     * và xác minh giá tường minh cho đơn vị quy cách (không tự nhân giá cơ sở).
     */
    CheckoutUnitResolution resolveForCheckout(
            String merchantId, String storeId, String productId,
            String baseUnitCode, String requestedSellingUnitCode, BigDecimal sellingQuantity);
}
