package com.posadvance.platform.price.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Contract đọc giá chuẩn của module Price (Đợt 4 Commit 2a, kế hoạch
 * Mục 5.1/12.1; khớp liên thông Đợt 5 Mục 10.3).
 *
 * <p>Khóa liên module là {@code (merchantId, productId, unitCode)}:
 * {@code productId} là khóa nghiệp vụ canonical của Product một bảng
 * (Đợt 3B), {@code unitCode} là mã đơn vị bán đã gắn trên sản phẩm
 * (Đợt 3A). Không dùng assignment id, không dùng uom_id.</p>
 *
 * <p>Giải giá đúng bốn tầng tenant theo ADR-PRICING-004:
 * STORE_SCHEDULED &gt; STORE_BASE &gt; MERCHANT_SCHEDULED &gt;
 * MERCHANT_BASE &gt; {@code PRICE_NOT_CONFIGURED}. Không fallback
 * System base, không suy giá đơn vị lớn từ đơn vị nhỏ (Lon có giá,
 * Thùng chưa cấu hình thì Thùng trả PRICE_NOT_CONFIGURED, không nhân
 * hệ số, không trả 0). Giá 0 đã cấu hình là giá hợp lệ:
 * {@code configured=true, price=0}; chưa cấu hình là
 * {@code configured=false, reason=PRICE_NOT_CONFIGURED, price=null}.</p>
 *
 * <p>Lịch giá nửa mở {@code [startsAt, endsAt)} trên TIMESTAMPTZ:
 * {@code atTime == startsAt} ăn lịch, {@code atTime == endsAt} hết
 * hiệu lực rơi xuống tầng dưới; lịch liền kề không chồng nhau.
 * {@code atTime} null nghĩa là thời điểm hiện tại.</p>
 *
 * <p>Zero N+1: tối đa một query cho mỗi tầng trong một lượt gọi, bất
 * kể số khóa/số Điểm. Guard rỗng: khóa rỗng (và với
 * {@link #resolveEffectivePricesForStores} cả danh sách Điểm rỗng)
 * trả Map rỗng ngay, không bắn SQL {@code IN ()}. Caller chịu trách
 * nhiệm xác minh WorkingContext/tenant trước khi gọi; merchantId ở
 * đây là phạm vi đã xác minh, không phải bằng chứng phân quyền.</p>
 *
 * <p>Promotion áp sau giá gốc ở module của nó qua điểm nối hiện hữu;
 * contract này chỉ trả giá gốc kèm bằng chứng snapshot (tầng thắng,
 * priceRuleId, khoảng lịch, version), không JOIN bảng Promotion.</p>
 */
public interface PricingQueryApi {

    /** Lý do duy nhất khi chưa cấu hình giá. */
    String PRICE_NOT_CONFIGURED = "PRICE_NOT_CONFIGURED";

    /** Tầng giá thắng trong bốn tầng tenant (không có System base). */
    enum AppliedTier {
        STORE_SCHEDULED,
        STORE_BASE,
        MERCHANT_SCHEDULED,
        MERCHANT_BASE
    }

    /** Khóa sản phẩm + đơn vị bán; unitCode chuẩn hóa hoa, trim. */
    record ProductUnitKey(String productId, String unitCode) {
        public ProductUnitKey {
            productId = productId == null ? null : productId.trim();
            unitCode = unitCode == null ? null
                    : unitCode.trim().toUpperCase(Locale.ROOT);
        }

        public boolean isValid() {
            return productId != null && !productId.isBlank()
                    && unitCode != null && !unitCode.isBlank();
        }
    }

    /**
     * Khóa theo Điểm Kinh Doanh; {@code storeId} null là tầng Chuỗi
     * Kinh Doanh (kết quả kèm theo của
     * {@link #resolveEffectivePricesForStores} để Đợt 5 đối chiếu
     * trần khuyến mãi lúc PUBLISH).
     */
    record StoreProductUnitKey(String storeId, String productId, String unitCode) {
        public StoreProductUnitKey {
            storeId = storeId == null || storeId.isBlank() ? null : storeId.trim();
            productId = productId == null ? null : productId.trim();
            unitCode = unitCode == null ? null
                    : unitCode.trim().toUpperCase(Locale.ROOT);
        }

        public ProductUnitKey productUnitKey() {
            return new ProductUnitKey(productId, unitCode);
        }
    }

    /**
     * Giá hiệu lực của một cặp (sản phẩm, đơn vị) tại một Điểm
     * ({@code storeId} null = giải ở cấp Chuỗi). Đủ bằng chứng để
     * Order/POS snapshot bất biến lúc thanh toán: tầng thắng,
     * priceRuleId, khoảng lịch (chỉ tầng lịch mới có), version.
     * Tiền là BigDecimal, không qua double/float.
     */
    record EffectivePriceView(
            String storeId,
            String productId,
            String unitCode,
            boolean configured,
            String reason,
            BigDecimal price,
            String currency,
            String pricingMode,
            AppliedTier appliedTier,
            String priceRuleId,
            Instant startsAt,
            Instant endsAt,
            Long version) {

        public EffectivePriceView {
            if (configured) {
                if (price == null || price.signum() < 0 || appliedTier == null
                        || priceRuleId == null || priceRuleId.isBlank()) {
                    throw new IllegalArgumentException(
                            "configured price evidence is incomplete");
                }
                reason = null;
            } else {
                if (price != null || appliedTier != null || priceRuleId != null) {
                    throw new IllegalArgumentException(
                            "unconfigured price must not carry price evidence");
                }
                reason = PRICE_NOT_CONFIGURED;
            }
            if (currency == null || currency.isBlank()) {
                currency = "VND";
            }
            if (pricingMode == null || pricingMode.isBlank()) {
                pricingMode = "MANUAL";
            }
        }

        /** Chưa cấu hình giá: price null, không bao giờ bịa giá 0. */
        public static EffectivePriceView notConfigured(
                String storeId, String productId, String unitCode) {
            return new EffectivePriceView(storeId, productId, unitCode,
                    false, PRICE_NOT_CONFIGURED, null, "VND", "MANUAL",
                    null, null, null, null, null);
        }
    }

    /**
     * Giải giá hiệu lực theo lô cho một Điểm ({@code storeId} null
     * hoặc rỗng = chỉ hai tầng Chuỗi). Kết quả chứa mọi khóa hợp lệ
     * được yêu cầu, kể cả khóa chưa cấu hình giá.
     */
    Map<ProductUnitKey, EffectivePriceView> resolveEffectivePrices(
            String merchantId, String storeId,
            Collection<ProductUnitKey> keys, Instant atTime);

    /**
     * Ma trận giá của một Điểm theo sản phẩm: khóa ngoài là
     * productId, giá trị là giá hiệu lực của từng đơn vị đã có dòng
     * giá ở bất kỳ tầng nào (hợp các unit_code cấu hình của sản
     * phẩm, sắp xếp theo unitCode). Sản phẩm chưa có dòng giá nào
     * trả danh sách rỗng tường minh. Caller biết danh sách đơn vị
     * gắn trên sản phẩm (POS catalog) nên dùng
     * {@link #resolveEffectivePrices} với khóa đầy đủ để thấy cả
     * đơn vị chưa cấu hình giá.
     */
    Map<String, List<EffectivePriceView>> resolveStoreProductPriceMatrix(
            String merchantId, String storeId,
            Collection<String> productIds, Instant atTime);

    /**
     * Giải giá cho nhiều Điểm trong một lượt, số query cố định theo
     * tầng. Kết quả luôn kèm tầng Chuỗi ({@code storeId=null}) bên
     * cạnh từng Điểm yêu cầu, để đối chiếu giá Điểm có thể thấp hơn
     * giá Chuỗi (Đợt 5 trần 50% lúc PUBLISH chương trình phạm vi
     * Chuỗi). {@code storeIds} hoặc {@code keys} rỗng/null trả Map
     * rỗng ngay.
     */
    Map<StoreProductUnitKey, EffectivePriceView> resolveEffectivePricesForStores(
            String merchantId, Collection<String> storeIds,
            Collection<ProductUnitKey> keys, Instant atTime);
}
