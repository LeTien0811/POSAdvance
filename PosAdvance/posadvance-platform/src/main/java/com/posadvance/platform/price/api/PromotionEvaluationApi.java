package com.posadvance.platform.price.api;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;

/**
 * Contract engine khuyến mãi Multi-UOM (Đợt 5 Commit 2a, kế hoạch
 * Mục 5.1/10.1/10.2). Caller (Order/POS/Pricing quote) truyền giá hiệu
 * lực đã giải từ Pricing theo đúng {@code (productId, unitCode)} qua
 * Java API/snapshot; engine không JOIN SQL Pricing/Promotion và không
 * tự suy giá. {@code effectivePrice == null} nghĩa là
 * PRICE_NOT_CONFIGURED: dòng không được đánh giá khuyến mãi, không bịa
 * giá 0. Giá 0 đã cấu hình hợp lệ và không bao giờ âm sau giảm.
 *
 * <p>Chỉ chương trình PUBLISHED trong khoảng nửa mở
 * {@code [startsAt, endsAt)}, phạm vi Chuỗi Kinh Doanh hoặc đúng Điểm
 * Kinh Doanh, item đúng cả product lẫn unitCode (Lon không áp Thùng)
 * mới được xét. Chỉ FIXED_PRICE/PERCENT_OFF/AMOUNT_OFF được áp;
 * STACKING/BUY_X_GET_Y dữ liệu cũ đọc không vỡ nhưng không áp trong
 * engine này (chặn ghi 400 là Commit 2b). Không cộng dồn: mỗi dòng
 * tối đa một chương trình thắng theo comparator toàn cục bắc cầu
 * (xem PromotionSelection phía module Price).</p>
 *
 * <p>Ánh xạ hạn mức: kế hoạch Mục 10.2 viết max_claims/claimed_count
 * nhưng source thật là ngân sách budget_amount/budget_claimed_amount.
 * Engine lọc bỏ chương trình mà ngân sách còn lại không đủ cho giảm
 * ước tính của dòng trước khi chọn thắng (rớt hạng xuống chương
 * trình hợp lệ kế tiếp); chỉ race suất cuối lúc claim mới trả 409
 * PROMOTION_QUOTA_EXCEEDED.</p>
 *
 * <p>Batch: guard rỗng trả {@code Map.of()} không bắn SQL, số query
 * cố định (chương trình đang chạy + item theo lô + Điểm theo lô),
 * không N+1 theo số dòng. Caller chịu trách nhiệm xác minh
 * WorkingContext/tenant trước khi gọi; merchantId/storeId ở đây là
 * phạm vi đã xác minh, không phải bằng chứng phân quyền.</p>
 */
public interface PromotionEvaluationApi {

    /**
     * Một dòng giỏ đã có giá hiệu lực: {@code lineId} là khóa kết quả
     * (hai dòng cùng product/unit nhưng khác số lượng/giá vẫn phân
     * biệt được), {@code quantity} dùng kiểm tra minQuantity và ước
     * tính giảm của dòng cho luật rớt hạng cạn ngân sách.
     */
    record PricedLineKey(String lineId, String productId, String unitCode,
                         BigDecimal effectivePrice, BigDecimal quantity) {
        public PricedLineKey {
            lineId = lineId == null ? null : lineId.trim();
            productId = productId == null ? null : productId.trim();
            unitCode = unitCode == null || unitCode.isBlank() ? null
                    : unitCode.trim().toUpperCase(Locale.ROOT);
        }

        /** Dòng đủ khóa để đánh giá; thiếu khóa/giá/số lượng thì bỏ qua. */
        public boolean isEvaluable() {
            return lineId != null && !lineId.isBlank()
                    && productId != null && !productId.isBlank()
                    && unitCode != null
                    && effectivePrice != null && effectivePrice.signum() >= 0
                    && quantity != null && quantity.signum() > 0;
        }
    }

    /**
     * Kết quả thắng của một dòng, đủ bằng chứng snapshot OrderItem:
     * giảm danh nghĩa/thực áp tính theo một đơn vị bán
     * ({@code nominalDiscount}/{@code appliedDiscount}), giá sau giảm
     * một đơn vị, giảm ước tính cả dòng để đối chiếu ngân sách/claim,
     * cờ chạm trần pháp lý 50% và cờ chương trình tập trung.
     * Trần 50% clamp RoundingMode.DOWN theo scale tiền tệ 2 (khớp
     * PromotionMath/line total hiện hữu), trừ concentratedProgram.
     */
    record PromotionEvaluationView(
            String lineId,
            String productId,
            String unitCode,
            String promotionId,
            Long promotionVersion,
            String promotionItemId,
            String promotionName,
            PromotionPricingMethod pricingMethod,
            BigDecimal value,
            BigDecimal minQuantity,
            BigDecimal effectivePrice,
            BigDecimal nominalDiscount,
            BigDecimal appliedDiscount,
            BigDecimal estimatedLineDiscount,
            BigDecimal unitPriceAfterDiscount,
            boolean cappedByLegalLimit,
            boolean concentratedProgram) {
    }

    /**
     * Đánh giá theo lô cho một Chuỗi Kinh Doanh tại một Điểm Kinh
     * Doanh ({@code storeId} null = chỉ chương trình phạm vi Chuỗi).
     * Kết quả khóa theo {@code lineId}, chỉ chứa dòng có chương trình
     * thắng; dòng PRICE_NOT_CONFIGURED/không khớp vắng mặt tường minh.
     * {@code atTime} null nghĩa là thời điểm hiện tại.
     */
    Map<String, PromotionEvaluationView> evaluateBatch(
            String merchantId, String storeId,
            Collection<PricedLineKey> lines, Instant atTime);
}
