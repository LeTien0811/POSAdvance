package com.posadvance.platform.finance.api.query;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Finance-owned read port. Adapter locks only the approval row; never calls OrderService.
 * Finance must acquire the authoritative Order lock BEFORE this port and before Payment/shift locks. */
public interface CashRefundApprovalLookup {
    record Approval(UUID returnCaseId, String orderId, String merchantId, String storeId,
                    BigDecimal approvedAmount, BigDecimal actualRefundedAmount, String refundStatus,
                    BigDecimal cashRefundAmount) {
        /** Duong cu mot kenh: cashRefundAmount null = chua co ke hoach phan bo 6A-5b. */
        public Approval(UUID returnCaseId, String orderId, String merchantId, String storeId,
                        BigDecimal approvedAmount, BigDecimal actualRefundedAmount, String refundStatus) {
            this(returnCaseId, orderId, merchantId, storeId, approvedAmount,
                    actualRefundedAmount, refundStatus, null);
        }
    }
    Optional<Approval> lock(UUID returnCaseId, String merchantId, String storeId);
}
