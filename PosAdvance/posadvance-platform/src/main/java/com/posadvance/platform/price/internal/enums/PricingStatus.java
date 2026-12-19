package com.posadvance.platform.price.internal.enums;

/**
 * Vòng đời lịch giá (Đợt 4, V5_145): DRAFT -> ACTIVE ->
 * CANCELLED/SUPERSEDED. PUBLISHED cũ đã chuẩn hóa thành ACTIVE ở
 * migration và mọi caller scheduled-pricing (PromotionStatus.PUBLISHED
 * là vòng đời khuyến mãi, không liên quan). EXPIRED là trạng thái hiển
 * thị tính động (ACTIVE + ends_at <= now), không lưu DB, không cron.
 */
public enum PricingStatus {
    DRAFT,
    ACTIVE,
    CANCELLED,
    SUPERSEDED
}
