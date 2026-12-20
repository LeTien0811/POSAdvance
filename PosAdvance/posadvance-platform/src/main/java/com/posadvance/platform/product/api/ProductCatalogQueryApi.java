package com.posadvance.platform.product.api;

import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.api.VatClassificationApi.VatSummaryView;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Contract đọc catalog Product một bảng (Đợt 3B Commit 2a, mục 5.1 kế
 * hoạch) cho POS/Pricing/Order/Inventory. Module ngoài chỉ phụ thuộc
 * interface này, không query product_schema/catalog_schema trực tiếp.
 *
 * <p>Quy ước chung: merchantId do caller lấy từ WorkingContext đã xác
 * minh; khi request có actor thuộc Merchant khác thì implementation
 * fail-closed 403, không tin tenant client khai. Mọi batch có empty
 * guard: input rỗng/null/toàn blank trả Map/List rỗng, không bắn SQL
 * {@code IN ()}. Số query cố định theo trang/lô (batch-fetch quy đổi,
 * Category, UOM, VAT, giá), không tăng theo số sản phẩm (zero N+1).
 * Cache-ready theo merchantId/storeId, chưa bật Redis đợt này.</p>
 *
 * <p>Trạng thái giá: {@code priceConfigured=true} kèm
 * {@code effectivePrice} thật (giá 0 là giá đã cấu hình hợp lệ);
 * chưa cấu hình thì {@code priceConfigured=false},
 * {@code priceStatus="PRICE_NOT_CONFIGURED"} và effectivePrice null,
 * tuyệt đối không bịa giá 0. Đợt 4 Commit 2a: giá đúng từng đơn vị
 * qua PricingQueryApi của module Price (ADR-PRICING-004 bốn tầng
 * tenant, không fallback System base, không tự nhân giá cơ sở cho
 * đơn vị phụ, một lệnh gọi lô cho cả trang POS); giá hiển thị đơn vị
 * cơ sở vẫn kèm khuyến mãi qua ProductPricingLookupSpi như trước.</p>
 */
public interface ProductCatalogQueryApi {

    /** Tóm tắt Product của đúng Merchant (initial_product=false). */
    record ProductSummaryView(
            String productId,
            String merchantId,
            String name,
            String description,
            String imageUrl,
            String sku,
            String baseBarcode,
            String baseUomCode,
            String vatClassificationCode,
            String productKind,
            String status,
            boolean trackInventory,
            String sourceProductId,
            String categoryId,
            CategorySummaryView category,
            UnitDto baseUom,
            VatSummaryView vat,
            long version) {
    }

    /** Một dòng quy đổi ACTIVE của Product (gồm dòng base). */
    record ProductUomLine(
            String uomCode,
            String displayName,
            String symbol,
            BigDecimal conversionFactor,
            String barcode,
            boolean base,
            boolean defaultSelling,
            boolean defaultPurchasing,
            String status,
            long version) {
    }

    /**
     * Kết quả quét POS: đơn vị quét trúng (barcode dòng ACTIVE, hoặc
     * dòng base khi khớp SKU), hệ số quy đổi về base, trạng thái giá
     * của đúng đơn vị đó và effectiveSellable tính từ Product ACTIVE +
     * dòng quy đổi ACTIVE + store setting (selling_enabled,
     * pos_visible; không có dòng setting = được bán + hiển thị).
     * Product chưa bán được vẫn trả về kèm effectiveSellable=false để
     * POS báo đúng lý do; chỉ Product ngoài Merchant/mẫu SYSTEM mới
     * vắng mặt (anti-enumeration).
     */
    record PosSellableView(
            ProductSummaryView product,
            String scannedUomCode,
            BigDecimal conversionFactor,
            String barcode,
            boolean baseUnit,
            boolean sellingEnabled,
            boolean posVisible,
            boolean effectiveSellable,
            boolean priceConfigured,
            String priceStatus,
            BigDecimal effectivePrice,
            String currencyCode,
            String priceTier,
            String priceReason) {

        /** Constructor tương thích caller cũ (chưa có tầng/lý do giá). */
        public PosSellableView(ProductSummaryView product, String scannedUomCode,
                BigDecimal conversionFactor, String barcode, boolean baseUnit,
                boolean sellingEnabled, boolean posVisible, boolean effectiveSellable,
                boolean priceConfigured, String priceStatus,
                BigDecimal effectivePrice, String currencyCode) {
            this(product, scannedUomCode, conversionFactor, barcode, baseUnit,
                    sellingEnabled, posVisible, effectiveSellable, priceConfigured,
                    priceStatus, effectivePrice, currencyCode, null,
                    priceConfigured ? null : "PRICE_NOT_CONFIGURED");
        }
    }

    /** Giá hiệu lực đúng một đơn vị bán (PricingQueryApi, trước khuyến mãi). */
    record UnitPriceView(
            String uomCode,
            boolean priceConfigured,
            String priceReason,
            BigDecimal effectivePrice,
            String currencyCode,
            String priceTier) {
    }

    /** Tham số catalog bán tại Điểm Kinh Doanh; page/size được chuẩn hóa an toàn. */
    record StoreCatalogQuery(
            String merchantId,
            String storeId,
            String keyword,
            String categoryId,
            int page,
            int size) {
    }

    /** Một sản phẩm bán được tại Điểm kèm quy đổi ACTIVE và trạng thái giá base. */
    record StoreSellableItem(
            ProductSummaryView product,
            List<ProductUomLine> uomLines,
            boolean sellingEnabled,
            boolean posVisible,
            Integer displayOrder,
            boolean effectiveSellable,
            boolean priceConfigured,
            String priceStatus,
            BigDecimal effectivePrice,
            String currencyCode,
            String priceTier,
            String priceReason,
            List<UnitPriceView> unitPrices) {

        /** Constructor tương thích caller cũ (chưa có giá theo đơn vị). */
        public StoreSellableItem(ProductSummaryView product,
                List<ProductUomLine> uomLines, boolean sellingEnabled,
                boolean posVisible, Integer displayOrder, boolean effectiveSellable,
                boolean priceConfigured, String priceStatus,
                BigDecimal effectivePrice, String currencyCode) {
            this(product, uomLines, sellingEnabled, posVisible, displayOrder,
                    effectiveSellable, priceConfigured, priceStatus, effectivePrice,
                    currencyCode, null,
                    priceConfigured ? null : "PRICE_NOT_CONFIGURED", List.of());
        }
    }

    record PageResult<T>(List<T> content, long totalElements, int page, int size) {
    }

    /** Khóa Product + đơn vị cho validate giao dịch (Đợt 4: ProductUnitKey). */
    record ProductUomKey(String productId, String uomCode) {
    }

    /**
     * Dòng quy đổi đã xác minh cho giao dịch: Product thuộc đúng
     * Merchant, initial_product=false, Product ACTIVE, dòng quy đổi
     * ACTIVE, hệ số >= 1. Khóa không hợp lệ vắng mặt trong Map trả về
     * (caller fail-closed), không ném lỗi lộ tenant khác.
     */
    record ProductUomView(
            String productId,
            String merchantId,
            String uomCode,
            String baseUomCode,
            BigDecimal conversionFactor,
            boolean base,
            String barcode,
            String productStatus,
            String productKind,
            String vatClassificationCode,
            long conversionVersion,
            long productVersion) {
    }

    /**
     * Phụ thuộc của một Product (mẫu SYSTEM hoặc sản phẩm Merchant)
     * cho cổng ngưng/xóa và khóa trường sau giao dịch. Chỉ số tổng
     * hợp, không lộ tenant: adoptionCount là tổng lượt adopt trên toàn
     * hệ thống khi product là mẫu. hasTransactions qua EXISTS API của
     * inventory/order (không query chéo schema từ product).
     */
    record ProductDependencySummary(
            String productId,
            boolean exists,
            boolean initialProduct,
            String merchantId,
            long adoptionCount,
            long conversionCount,
            long storeSettingCount,
            long orderItemCount,
            long inventoryDependencyCount,
            boolean hasTransactions,
            boolean inUse) {
    }

    /**
     * Tóm tắt theo lô trong phạm vi Merchant: một query Product +
     * assignment + barcode base, batch Category/UOM/VAT. Product của
     * Merchant khác hoặc mẫu SYSTEM bị loại khỏi kết quả.
     */
    Map<String, ProductSummaryView> findSummariesByIds(
            String merchantId, Collection<String> productIds);

    /**
     * Quét barcode/SKU tại POS: một index seek lower(barcode) trên
     * dòng quy đổi ACTIVE của đúng Merchant, không trúng thì fallback
     * SKU (không phân biệt hoa thường, trim) về dòng base. Lọc
     * initial_product=false qua assignment. scanCode rỗng trả empty.
     */
    Optional<PosSellableView> findPosSellableByScanCode(
            String merchantId, String storeId, String scanCode);

    /**
     * Don vi ban ACTIVE theo lo san pham cua dung Chuoi (6B-1A-FIX2,
     * cho dropdown doi don vi cua dong gio sau F5): mot query cho ca
     * danh sach, khoa theo productId, san pham ngoai Chuoi/khong co
     * don vi ACTIVE thi vang mat khoi Map. Input rong tra Map.of().
     * Caller da xac minh WorkingContext/tenant.
     */
    default Map<String, List<ProductUomLine>> findActiveUnitsByProductIds(
            String merchantId, Collection<String> productIds) {
        throw new UnsupportedOperationException(
                "findActiveUnitsByProductIds chua duoc cai dat");
    }

    /**
     * Catalog bán được tại Điểm: lọc Merchant/ACTIVE/store setting
     * (selling_enabled + pos_visible) TRƯỚC phân trang trong SQL,
     * batch-fetch quy đổi/Category/UOM/VAT/giá theo trang. Tổng số
     * query cố định theo trang, không tăng theo số sản phẩm.
     */
    PageResult<StoreSellableItem> searchStoreSellableCatalog(StoreCatalogQuery query);

    /** Danh mục POS còn ACTIVE và có ít nhất một sản phẩm bán được tại Điểm (6B-1-BE). */
    record PosCategoryView(
            String categoryId,
            String code,
            String name,
            Integer sortOrder,
            long productCount) {
    }

    /**
     * Danh mục cho thanh lọc POS tại Điểm: chỉ danh mục ACTIVE thuộc
     * phạm vi Chuỗi (SYSTEM dùng chung + riêng của Chuỗi) và có sản
     * phẩm ACTIVE được bán + hiển thị POS tại Điểm đó. Caller (Order)
     * đã cưỡng chế POS_OPERATION + WorkingContext; merchantId/storeId
     * ở đây là phạm vi đã xác minh, không nhận từ client.
     */
    default List<PosCategoryView> listStorePosCategories(
            String merchantId, String storeId) {
        throw new UnsupportedOperationException(
                "listStorePosCategories chưa được cài đặt");
    }

    /**
     * Một sản phẩm catalog tại Điểm theo productId (6A-3, cho quét
     * barcode trả đủ đơn vị/giá từng đơn vị). Chỉ trả khi Product
     * ACTIVE thuộc đúng Chuỗi và được bán + hiển thị POS tại Điểm;
     * ngoài phạm vi trả empty, không lộ tenant khác.
     */
    default Optional<StoreSellableItem> findStoreSellableItem(
            String merchantId, String storeId, String productId) {
        throw new UnsupportedOperationException(
                "findStoreSellableItem chưa được cài đặt");
    }

    /** Cài đặt bán tại Điểm của một Product; không có dòng setting = được bán + hiển thị POS. */
    record StoreSellableSetting(
            String productId,
            boolean sellingEnabled,
            boolean posVisible,
            Integer displayOrder) {
    }

    /**
     * Cài đặt bán tại Điểm theo lô cho cart/POS (6A-3): một query cho
     * cả danh sách, khóa theo productId, Product không có dòng setting
     * trả sellingEnabled=true, posVisible=true. Input rỗng trả Map.of().
     * Caller đã xác minh WorkingContext/tenant; merchantId/storeId ở
     * đây là phạm vi đã xác minh.
     */
    default Map<String, StoreSellableSetting> findStoreSellableSettings(
            String merchantId, String storeId, Collection<String> productIds) {
        throw new UnsupportedOperationException(
                "findStoreSellableSettings chưa được cài đặt");
    }

    /**
     * Xác minh + khóa FOR SHARE dòng quy đổi cho giao dịch của caller
     * (caller gọi trong transaction ghi của mình, thứ tự khóa Product
     * tăng dần rồi dòng quy đổi). Input rỗng trả Map.of().
     */
    Map<ProductUomKey, ProductUomView> validateProductUomForTransaction(
            String merchantId, Collection<ProductUomKey> keys);

    /** Breakdown phụ thuộc của một Product; không tồn tại trả exists=false, số 0. */
    ProductDependencySummary countProductDependencies(String productId);

    /**
     * Một dòng nền sản phẩm/đơn vị cho bảng giá (Đợt 4 Commit 2b):
     * Product ACTIVE thuộc đúng Chuỗi Kinh Doanh + dòng quy đổi
     * ACTIVE. Module Product sở hữu nền này; module Price lọc trạng
     * thái giá (CONFIGURED/NOT_CONFIGURED/SCHEDULED) trên khóa của
     * từng trang/chunk, không query chéo product_schema và không
     * nạp toàn bộ danh mục vào RAM.
     */
    record ProductUnitCandidate(
            String productId,
            String merchantId,
            String name,
            String sku,
            String categoryId,
            String categoryName,
            String unitCode,
            String unitName,
            boolean baseUnit,
            String productStatus,
            String productKind,
            boolean trackInventory,
            String vatClassificationCode,
            long productVersion) {
    }

    /** Tham số nền bảng giá; keyword literal locate() tên/SKU/mã đơn vị. */
    record ProductUnitCandidateQuery(
            String merchantId,
            String keyword,
            String categoryId,
            int page,
            int size) {
    }

    /**
     * Trang nền sản phẩm/đơn vị ACTIVE lọc trước phân trang phía DB
     * (keyword/category), COUNT cùng điều kiện, sắp xếp ổn định
     * tên -> SKU -> mã đơn vị -> productId để caller quét chunk cho
     * bộ lọc trạng thái giá vẫn đúng total/page.
     */
    default PageResult<ProductUnitCandidate> pageProductUnitCandidates(
            ProductUnitCandidateQuery query) {
        throw new UnsupportedOperationException(
                "pageProductUnitCandidates chưa được cài đặt");
    }
}
