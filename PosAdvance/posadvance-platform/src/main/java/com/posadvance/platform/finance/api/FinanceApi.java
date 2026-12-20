package com.posadvance.platform.finance.api;

import com.posadvance.platform.finance.api.dto.CreatePaymentCommand;
import com.posadvance.platform.finance.api.dto.FinanceSummaryDto;
import com.posadvance.platform.finance.api.dto.PaymentLinkResult;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Public Contract for Finance operations accessible by other modules (Analytics, Order).
 */
public interface FinanceApi {

    /** Issue only inside the transaction inserting a NEW, server-ID CASH order.
     * Persist as payment_reference on that new Order; never update legacy Orders with it.
     * No PaymentTransaction is created. Existing Order/Payment evidence rejects issuance. */
    String prepareNewOfflineOrder(String orderId, String merchantId, String storeId);

    /** Mandatory write transaction; locks the authoritative Order FIRST and retains
     * that lock until the caller commits cancellation + stock compensation atomically.
     * True ONLY for matching new offline CASH provenance, AWAITING_PAYMENT and zero
     * Payment records. Every initialization/payment writer must use the same Order
     * lock and reject terminal Orders; QR always rejects offline provenance.
     * Legacy/online/unknown/outage are NOT proof of safety. Never call as a detached check. */
    boolean canCancelUnpaidOrder(String orderId, String merchantId, String storeId);

    /**
     * Create PayOS payment link or process cash transaction.
     */
    PaymentLinkResult createPaymentLink(CreatePaymentCommand command);

    /**
     * Record a direct payment transaction (e.g. CASH / Manual at counter) with verified storeId.
     */
    void recordDirectPaymentTransaction(String orderId, String merchantId, String storeId, BigDecimal amount, String paymentMethod);

    /** POS cash confirm gắn MoneyAccount: tiền vào sổ quỹ cùng transaction với
     * PaymentTransaction; moneyAccountId null = tự chọn quỹ duy nhất của Store. */
    default void recordDirectPaymentTransaction(String orderId, String merchantId, String storeId,
            BigDecimal amount, String paymentMethod, UUID moneyAccountId, String actorMembershipId) {
        recordDirectPaymentTransaction(orderId, merchantId, storeId, amount, paymentMethod);
    }

    /** Ghi nhận MỘT phần đã thực thu của checkout giỏ đã chốt (tiền mặt hoặc
     * chuyển khoản thủ công), đối chiếu phân bổ thanh toán đã lưu của đơn.
     * Cùng transaction với checkout: Finance từ chối thì toàn bộ checkout
     * rollback. Khóa chống trùng theo allocationId; phần nợ không gọi hàm
     * này. actorMembershipId là thành viên đã xác minh ở checkout, không lấy
     * từ request. KHÔNG phát PaymentCompletedEvent (đơn kết hợp chưa thu hết). */
    default void recordCheckoutCollectedPayment(String allocationId, String orderId,
            String merchantId, String storeId, BigDecimal amount, String paymentMethod,
            String actorMembershipId) {
        throw new IllegalStateException("CHECKOUT_COLLECTED_PAYMENT_UNAVAILABLE");
    }

    /**
     * Get aggregate financial summary (revenue and transaction count) for one store (all historical SUCCESS transactions).
     */
    FinanceSummaryDto getFinanceSummary(String storeId);

    /**
     * Get total successful revenue for one store (all historical SUCCESS transactions).
     */
    BigDecimal getTotalRevenue(String storeId);

    /**
     * Get total count of successful transactions for one store (all historical SUCCESS transactions).
     */
    long getTotalTransactionCount(String storeId);
}
