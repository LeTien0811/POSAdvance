package com.posadvance.platform.price.api;

import java.math.BigDecimal;

/**
 * Contract công khai chốt ngân sách khuyến mãi cho module bán hàng
 * (Đợt 5 Commit 2a; supersede một phần DEC-08, xem dưới).
 *
 * <p>Claim nguyên tử trong cùng transaction của caller: khóa hàng
 * Promotion, kiểm tra hiệu lực [startsAt, endsAt) và cập nhật
 * budget_claimed_amount có điều kiện không vượt budget_amount. Hạn
 * mức thật là ngân sách (kế hoạch Mục 10.2 viết max_claims nhưng
 * source không có cột đó); hết suất/race suất cuối trả 409
 * {@code PROMOTION_QUOTA_EXCEEDED}. Idempotent theo (promotionId,
 * sourceType, sourceId): retry cùng nguồn trả claim cũ, không trừ
 * ngân sách hai lần. Merchant không khớp bị che như không tồn tại
 * (404), không lộ dữ liệu tenant khác.</p>
 *
 * <p>Release chỉ dành cho hủy trước hoàn tất, thanh toán thất bại
 * hoặc frozen hết hạn, idempotent theo (claimId, releaseRef) qua
 * ledger promotion_claim_releases hiện hữu (return_id đóng vai
 * releaseRef, không tạo khóa song song). <b>Trả hàng sau hoàn tất
 * không hoàn suất/ngân sách</b> theo quyết định Đợt 5 Mục 2.7, thay
 * thế cơ chế hoàn ngân sách khi trả hàng của DEC-08 cũ:
 * {@link #releasePartialForSource} giữ chữ ký cho caller cũ nhưng
 * không còn release.</p>
 */
public interface PromotionClaimApi {

    /**
     * Ảnh chụp claim đã chốt; status CLAIMED, PARTIALLY_RELEASED hoặc
     * RELEASED. remainingAmount = discountAmount - releasedAmount.
     */
    record ClaimView(String claimId, String promotionId, String merchantId,
                     String sourceType, String sourceId,
                     BigDecimal discountAmount, BigDecimal releasedAmount,
                     BigDecimal remainingAmount, String status) {
    }

    /**
     * Kết quả đường trả hàng cũ: từ Đợt 5 releasedAmount luôn 0 vì
     * trả hàng sau hoàn tất không hoàn suất; duplicate giữ nghĩa
     * returnId đã được ghi ledger trước đó (dữ liệu lịch sử).
     */
    record PartialReleaseView(String returnId, BigDecimal releasedAmount, boolean duplicate) {
    }

    /**
     * Chốt ngân sách cho một nguồn nghiệp vụ (vd sourceType=ORDER,
     * sourceId=orderId). discountAmount phải &gt;= 0; vượt ngân sách
     * trả 409 {@code PROMOTION_QUOTA_EXCEEDED}, promotion không
     * PUBLISHED/hết hiệu lực trả 409 {@code PROMOTION_NOT_ACTIVE} và
     * transaction của caller rollback toàn bộ.
     */
    ClaimView claim(String merchantId, String promotionId, String sourceType,
                    String sourceId, BigDecimal discountAmount);

    /**
     * Hoàn phần ngân sách còn lại của một claim khi hủy trước hoàn
     * tất/thanh toán thất bại/frozen hết hạn; idempotent theo
     * releaseRef xác định từ nguồn, gọi lại là no-op.
     */
    void release(String merchantId, String promotionId, String sourceType, String sourceId);

    /**
     * Hoàn phần còn lại của mọi claim chưa RELEASED của một nguồn
     * với releaseRef tường minh của caller (vd ORDER_CANCEL:{orderId},
     * PAYMENT_FAILED:{orderId}, FROZEN_EXPIRED:{cartId}): mỗi claim
     * ghi tối đa một dòng ledger cho releaseRef này nên retry cùng
     * releaseRef không hoàn hai lần. Không có claim nào là no-op để
     * đơn không khuyến mãi hủy bình thường. Trả số claim đã release
     * trong lần gọi này.
     */
    int releaseForSource(String merchantId, String sourceType, String sourceId,
                         String releaseRef);

    /** Bản releaseRef mặc định xác định từ nguồn, giữ caller hiện hữu. */
    int releaseForSource(String merchantId, String sourceType, String sourceId);

    /**
     * Đường trả hàng một phần của DEC-08 cũ, đã bị quyết định Đợt 5
     * Mục 2.7 supersede: trả hàng sau hoàn tất không hoàn suất nên
     * phương thức này không release ngân sách nữa, chỉ xác thực dữ
     * kiện đầu vào và trả releasedAmount 0. Giữ chữ ký để caller cũ
     * không vỡ biên dịch; caller mới không dùng cho trả hàng.
     */
    PartialReleaseView releasePartialForSource(String merchantId, String sourceType,
                                               String sourceId, String returnId,
                                               BigDecimal returnedBasis,
                                               BigDecimal totalBasis);
}
