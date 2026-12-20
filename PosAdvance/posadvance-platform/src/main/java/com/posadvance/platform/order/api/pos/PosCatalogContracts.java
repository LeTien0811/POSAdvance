package com.posadvance.platform.order.api.pos;

import java.math.BigDecimal;
import java.util.List;

/**
 * Contract POS catalog đóng băng cho FE 6B-1 (Đợt 6, 6A-3).
 *
 * <p>Thu ngân chỉ cần quyền POS_OPERATION tại đúng Điểm Kinh Doanh;
 * Backend lấy Chuỗi Kinh Doanh từ WorkingContext đã xác minh, không
 * nhận merchantId từ client và không đòi quyền quản trị giá. Giá là
 * giá hiệu lực bốn tầng đúng từng đơn vị (chưa khuyến mãi/VAT);
 * khuyến mãi + VAT được tính ở giỏ theo số lượng thật. Giá 0 đã cấu
 * hình là {@code priceConfigured=true}; chưa cấu hình là
 * {@code priceConfigured=false, priceStatus=PRICE_NOT_CONFIGURED,
 * effectivePrice=null}, không bịa 0. Tồn khả dụng theo đơn vị bán;
 * SERVICE/không theo dõi tồn trả số lượng null + stockStatus
 * UNTRACKED (không giới hạn), không bịa tồn 0.</p>
 */
public final class PosCatalogContracts {
    private PosCatalogContracts() {
    }

    /** Một đơn vị bán được của sản phẩm tại Điểm. */
    public record UnitOption(
            String unitCode,
            String displayName,
            String symbol,
            String barcode,
            boolean baseUnit,
            boolean defaultSelling,
            BigDecimal conversionFactor,
            boolean priceConfigured,
            String priceStatus,
            BigDecimal effectivePrice,
            String currencyCode,
            String priceTier,
            BigDecimal availableBaseQuantity,
            BigDecimal sellableQuantity,
            String stockStatus) {
    }

    /** Một sản phẩm trên lưới POS kèm mọi đơn vị bán ACTIVE. */
    public record Item(
            String productId,
            String name,
            String sku,
            String imageUrl,
            String categoryId,
            String categoryName,
            String productKind,
            boolean trackInventory,
            String defaultUnitCode,
            List<UnitOption> units) {
        public Item {
            units = units == null ? List.of() : List.copyOf(units);
        }
    }

    /** Danh mục lọc POS: chỉ ACTIVE, có sản phẩm bán được tại Điểm. */
    public record Category(
            String categoryId,
            String code,
            String name,
            Integer sortOrder,
            long productCount) {
    }

    /** Trang catalog POS (phân trang server-side). */
    public record Page(
            List<Item> content,
            long totalElements,
            int page,
            int size) {
        public Page {
            content = content == null ? List.of() : List.copyOf(content);
        }
    }

    /**
     * Kết quả quét barcode/SKU: {@code scannedUnitCode} là đúng đơn vị
     * của mã đã quét (Thùng ra Thùng, Lon ra Lon). Sản phẩm chưa bán
     * được vẫn trả về kèm {@code effectiveSellable=false} +
     * {@code sellableReason} để POS báo đúng lý do; mã không tồn tại
     * hoặc thuộc Chuỗi khác trả 404 POS_SCAN_NOT_FOUND, mã trùng trả
     * 409 PRODUCT_SCAN_CODE_AMBIGUOUS, không đoán sản phẩm.
     */
    public record ScanResult(
            Item item,
            String scannedUnitCode,
            boolean sellingEnabled,
            boolean posVisible,
            boolean effectiveSellable,
            String sellableReason) {
    }
}
