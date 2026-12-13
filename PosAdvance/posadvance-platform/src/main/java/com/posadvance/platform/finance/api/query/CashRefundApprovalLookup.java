package com.posadvance.platform.finance.api.query;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Finance-owned read port. Adapter locks only the approval row; never calls OrderService.
 * Finance must acquire the authoritative Order lock BEFORE this port and before Payment/shift locks. */
public interface CashRefundApprovalLookup {
    record Approval(UUID returnCaseId, String orderId, String merchantId, String storeId,
                    BigDecimal approvedAmount, BigDecimal actualRefundedAmount, String refundStatus) { }
    Optional<Approval> lock(UUID returnCaseId, String merchantId, String storeId);
}
