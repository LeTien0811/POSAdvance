package com.posadvance.platform.finance.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** FIN-07 contract sổ nợ khách do Finance sở hữu; module khác không chạm bảng nợ trực tiếp. */
public interface CustomerDebtApi {
    /**
     * BCR-02 phân bổ thủ công: người dùng chọn tường minh khoản nợ gốc
     * (CHARGE entry) của đúng khách và số tiền phân bổ cho từng khoản.
     * Không FIFO, không mặc định, không tự chuyển phần thừa sang khoản khác
     * và không ghi nhận tiền trả trước (advance).
     */
    record Allocation(UUID chargeEntryId, BigDecimal amount) { }

    record DebtResult(UUID entryId, BigDecimal balance, boolean duplicate,
                      List<UUID> closedOrderIds, List<Allocation> allocations) {
        public DebtResult(UUID entryId, BigDecimal balance, boolean duplicate) {
            this(entryId, balance, duplicate, List.of(), List.of());
        }
        public DebtResult(UUID entryId, BigDecimal balance, boolean duplicate,
                          List<UUID> closedOrderIds) {
            this(entryId, balance, duplicate, closedOrderIds, List.of());
        }
    }

    /** Ghi nợ từ checkout: idempotent theo orderId, cùng transaction với đơn. */
    DebtResult chargeForOrder(UUID merchantId, UUID customerId, UUID orderId, BigDecimal amount, String note);

    /**
     * Trả nợ BCR-02: bắt buộc allocations thủ công, tổng phân bổ phải bằng
     * đúng số tiền thu; ghi REPAYMENT + từng allocation + biến động tiền vào
     * MoneyAccount nguyên tử, idempotency gắn với payload.
     */
    /**
     * BCR-03 trả hàng đơn ghi nợ: giảm đúng khoản CHARGE của đơn gốc
     * (phân bổ tường minh theo đơn, không FIFO), tối đa phần còn nợ của
     * đơn đó; phần vượt (đã trả một phần) trả về để chi tiền mặt.
     * Idempotent RETURN_ADJ:{returnCaseId}, không chạm MoneyAccount.
     * DebtResult.allocations chứa số đã điều chỉnh thực tế.
     */
    default DebtResult adjustForReturn(UUID merchantId, UUID actorMembershipId, UUID customerId,
                     UUID orderId, UUID returnCaseId, BigDecimal amount) {
        throw new UnsupportedOperationException("RETURN_DEBT_ADJUSTMENT_NOT_IMPLEMENTED");
    }

    DebtResult repay(UUID merchantId, UUID actorMembershipId, UUID customerId, UUID moneyAccountId,
                     BigDecimal amount, String idempotencyKey, String note,
                     List<Allocation> allocations);
}
