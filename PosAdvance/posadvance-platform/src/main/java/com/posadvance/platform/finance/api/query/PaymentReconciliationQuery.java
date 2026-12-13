package com.posadvance.platform.finance.api.query;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.List;

/** Finance-owned composite reporting port, not an Order/Payment mutation API.
 * Caller must pass backend-authorized Store IDs. Provider owns exact SQL paging. */
public interface PaymentReconciliationQuery {
    Page<PaymentReconciliationRow> query(List<String> scopedStoreIds,String filterStatus,Pageable pageable);
}
