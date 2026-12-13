package com.posadvance.platform.loyalty.api;
import java.math.BigDecimal; import java.time.Instant; import java.util.UUID;
/** Sổ điểm loyalty (DEC-08): pending → available khi fulfillment/payment đủ điều kiện,
 *  reverse khi trả/hủy, expire theo hạn. Số dư suy từ ledger, không phải cột mutable làm nguồn sự thật.
 *  Giá trị hợp lý (fair value) tách khỏi số điểm. */
public interface LoyaltyApi {
    enum EntryType { EARN_PENDING, RELEASE, REVERSE, EXPIRE, REDEEM }
    record Balance(long pendingPoints, long availablePoints, BigDecimal availableFairValue) {}
    /** Ghi điểm chờ cho một nguồn (order) — idempotent theo sourceKey. */
    void earnPending(String merchantId, UUID customerId, String sourceKey, long points,
                     BigDecimal fairValuePerPoint, Instant expiresAt);
    /** Giải phóng pending→available khi đủ điều kiện; gọi lại không nhân đôi. */
    void release(String merchantId, String sourceKey);
    /** Đảo ngược phần đã release/pending của nguồn (trả hàng/hủy), đúng một lần. */
    void reverse(String merchantId, String sourceKey, String reason);
    /** Hết hạn các lô available quá hạn của khách. Trả số điểm đã expire. */
    long expireDue(String merchantId, UUID customerId, Instant now);
    Balance balance(String merchantId, UUID customerId);
}
