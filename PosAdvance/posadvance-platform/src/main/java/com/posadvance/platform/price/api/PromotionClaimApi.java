package com.posadvance.platform.price.api;

import java.math.BigDecimal;

/**
 * Contract công khai chốt ngân sách khuyến mãi (DEC-08) cho module bán hàng.
 *
 * <p>Claim nguyên tử trong cùng transaction của caller: khóa hàng Promotion,
 * kiểm tra hiệu lực [startsAt, endsAt) và ngân sách còn lại trước khi ghi.
 * Idempotent theo (promotionId, sourceType, sourceId): retry cùng nguồn trả
 * claim cũ, không trừ ngân sách hai lần. Release bù trừ đúng một lần; gọi
 * lại sau khi đã RELEASED là no-op. Merchant không khớp bị che như không
 * tồn tại (404), không lộ dữ liệu tenant khác.</p>
 *
 * <p>Trả hàng một phần dùng {@link #releasePartialForSource}: release theo tỷ
 * lệ tích lũy của dữ liệu return bất biến, ghi ledger bất biến theo returnId,
 * không bao giờ release vượt discountAmount của claim; khi trả toàn bộ
 * (tỷ lệ = 1) phần còn lại được release đúng hết, hấp thụ sai số làm tròn.</p>
 */
public interface PromotionClaimApi {

    /**
     * Ảnh chụp claim đã chốt; status CLAIMED, PARTIALLY_RELEASED hoặc RELEASED.
     * remainingAmount = discountAmount - releasedAmount.
     */
    record ClaimView(String claimId, String promotionId, String merchantId,
                     String sourceType, String sourceId,
                     BigDecimal discountAmount, BigDecimal releasedAmount,
                     BigDecimal remainingAmount, String status) {
    }

    /**
     * Kết quả một lần release một phần: releasedAmount là tổng đã release bởi
     * returnId này (khi duplicate là số tiền của lần ghi gốc), duplicate=true
     * khi returnId đã được ghi trước đó với cùng dữ kiện tỷ lệ.
     */
    record PartialReleaseView(String returnId, BigDecimal releasedAmount, boolean duplicate) {
    }

    /**
     * Chốt ngân sách cho một nguồn nghiệp vụ (vd sourceType=ORDER,
     * sourceId=orderId). discountAmount phải >= 0; vượt ngân sách hoặc
     * promotion không PUBLISHED/hết hiệu lực thì từ chối 409 và transaction
     * của caller rollback toàn bộ.
     */
    ClaimView claim(String merchantId, String promotionId, String sourceType,
                    String sourceId, BigDecimal discountAmount);

    /** Hoàn phần ngân sách còn lại của một claim khi hủy/trả toàn bộ; idempotent. */
    void release(String merchantId, String promotionId, String sourceType, String sourceId);

    /**
     * Hoàn phần còn lại của mọi claim chưa RELEASED của một nguồn (hủy đơn/
     * trả toàn bộ), kể cả claim đã release một phần trước đó. Không có claim
     * nào là no-op để đơn không khuyến mãi hủy bình thường. Trả số claim đã
     * release trong lần gọi này.
     */
    int releaseForSource(String merchantId, String sourceType, String sourceId);

    /**
     * Release tỷ lệ tích lũy cho mọi claim của một nguồn khi trả hàng một phần.
     *
     * <p>{@code returnedBasis}/{@code totalBasis} là tỷ lệ tích lũy đã trả tính
     * từ dữ liệu bất biến của caller (vd số lượng đã nhận kiểm hàng / tổng số
     * lượng đã mua của đơn). Mục tiêu đã release của mỗi claim =
     * discountAmount × returnedBasis/totalBasis (làm tròn HALF_UP 2 chữ số,
     * chặn trần discountAmount); lần gọi này chỉ release phần chênh so với
     * releasedAmount hiện tại, nên các lần trả nối tiếp không cộng dồn sai số
     * và lần trả toàn bộ (returnedBasis = totalBasis) release đúng phần còn lại.</p>
     *
     * <p>Idempotent theo returnId: mỗi claim ghi tối đa một dòng ledger bất
     * biến cho một returnId kèm tỷ lệ đã dùng. Gọi lại cùng returnId + cùng tỷ
     * lệ trả duplicate=true, không release thêm; cùng returnId nhưng tỷ lệ
     * khác bị từ chối 409 {@code PROMOTION_RELEASE_RETURN_CONFLICT}. Tỷ lệ
     * giảm dần so với đã release (dữ liệu return mâu thuẫn) cũng bị từ chối
     * 409 thay vì thu hồi ngân sách đã hoàn. Không có claim nào là no-op.</p>
     */
    PartialReleaseView releasePartialForSource(String merchantId, String sourceType, String sourceId,
                                               String returnId, BigDecimal returnedBasis,
                                               BigDecimal totalBasis);
}
