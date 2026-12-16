package com.posadvance.platform.finance.api;

import java.math.BigDecimal;
import java.util.UUID;

/** FIN-07 contract sổ nợ khách do Finance sở hữu; module khác không chạm bảng nợ trực tiếp. */
public interface CustomerDebtApi {
    record DebtResult(UUID entryId, BigDecimal balance, boolean duplicate) { }

    /** Ghi nợ từ checkout: idempotent theo orderId, cùng transaction với đơn. */
    DebtResult chargeForOrder(UUID merchantId, UUID customerId, UUID orderId, BigDecimal amount, String note);

    /** Trả nợ: ghi REPAYMENT và biến động tiền vào MoneyAccount nguyên tử, idempotent theo key. */
    DebtResult repay(UUID merchantId, UUID actorMembershipId, UUID customerId, UUID moneyAccountId,
                     BigDecimal amount, String idempotencyKey, String note);
}
