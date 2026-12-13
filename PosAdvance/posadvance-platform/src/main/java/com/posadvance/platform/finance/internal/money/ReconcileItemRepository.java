package com.posadvance.platform.finance.internal.money;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repository ReconcileItem — mọi truy vấn đều kèm merchantId để giữ tenant isolation. */
public interface ReconcileItemRepository extends JpaRepository<ReconcileItem, UUID> {
    Optional<ReconcileItem> findByMerchantIdAndManualSourceKey(String merchantId, String manualSourceKey);

    boolean existsByMerchantIdAndStatus(String merchantId, String status);
}
