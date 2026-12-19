package com.posadvance.platform.product.api;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Contract công khai cho Danh mục Đơn vị tính hai lớp (SYSTEM +
 * đơn vị riêng của Chuỗi Kinh Doanh, Đợt 3A) và Quy đổi đơn vị bán
 * theo Product (Merchant). Các module Price, Order, Inventory chỉ
 * phụ thuộc interface này thay vì product.internal. Mã Merchant
 * không trùng mã SYSTEM (namespace SYS_) nên khóa code không mơ hồ
 * trong cùng Merchant.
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
            OffsetDateTime updatedAt,
            String source,
            String description,
            boolean fieldsLocked) {

        /** Constructor tương thích caller cũ: mặc định nguồn SYSTEM. */
        public UnitDto(String code, String displayName, String symbol, String unitGroup,
                String status, int decimalPrecision, boolean allowFractional,
                String standardBaseCode, BigDecimal standardFactor, long version,
                OffsetDateTime updatedAt) {
            this(code, displayName, symbol, unitGroup, status, decimalPrecision,
                    allowFractional, standardBaseCode, standardFactor, version,
                    updatedAt, "SYSTEM", null, false);
        }

        public UnitDto withFieldsLocked(boolean locked) {
            return new UnitDto(code, displayName, symbol, unitGroup, status,
                    decimalPrecision, allowFractional, standardBaseCode,
                    standardFactor, version, updatedAt, source, description, locked);
        }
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

    /**
     * Tóm tắt đơn vị theo mã cho đúng Merchant: một query SYSTEM + một
     * query merchant_units, hợp nhất theo code. Rỗng/null trả Map.of()
     * không SQL IN (). Không lọc status để hiển thị lịch sử.
     */
    Map<String, UnitDto> findSummariesByCodes(String merchantId, Collection<String> codes);

    /** Tóm tắt chỉ lớp SYSTEM cho System Portal. */
    Map<String, UnitDto> findSystemSummariesByCodes(Collection<String> codes);

    /**
     * Đơn vị chọn được của Merchant: SYSTEM ACTIVE + đơn vị riêng
     * ACTIVE của đúng Merchant, SYSTEM trước rồi tên tăng dần, giới
     * hạn an toàn trong implementation. Đợt 3B dùng cho gắn đơn vị cơ
     * sở; dropdown cũ GET /api/v1/units vẫn chỉ SYSTEM ACTIVE tới 3B.
     */
    List<UnitDto> findActiveSelectableUomsForMerchant(String merchantId);

    /**
     * Khóa FOR SHARE dòng đơn vị và xác minh ACTIVE + đúng phạm vi
     * trước khi tạo tham chiếu mới (chống TOCTOU với ngưng dùng).
     * requireSystemOnly chặn mã Merchant. Ngoài phạm vi/không tồn tại
     * trả lỗi nghiệp vụ rõ, không lộ tenant khác. Caller phải gọi
     * trong transaction ghi của mình để khóa có hiệu lực tới commit.
     */
    UnitDto lockAndValidateSelectableUom(String merchantId, String code,
            boolean requireSystemOnly);

    /**
     * Đếm phụ thuộc của đơn vị riêng lọc đúng merchantId (hai Merchant
     * có thể cùng mã riêng, không chặn chéo/không lộ tenant khác).
     * Đếm Product cơ sở + quy đổi trong product_schema; nhánh dòng
     * đơn hàng chưa đếm được trước Đợt 3B vì OrderItem chưa lưu nguồn
     * Merchant của mã đơn vị riêng (module boundary, không query
     * order_schema từ code mới).
     */
    long countActiveMerchantUomDependencies(String merchantId, String code);

    /** Breakdown phụ thuộc đơn vị riêng theo đúng Merchant. */
    UnitDependencySummary merchantUnitDependencies(String merchantId, String code);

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
