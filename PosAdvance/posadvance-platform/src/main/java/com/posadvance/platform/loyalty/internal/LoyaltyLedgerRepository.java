package com.posadvance.platform.loyalty.internal;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoyaltyLedgerRepository extends JpaRepository<LoyaltyLedgerEntry, UUID> {
    List<LoyaltyLedgerEntry> findByMerchantIdAndSourceKey(String merchantId, String sourceKey);

    List<LoyaltyLedgerEntry> findByMerchantIdAndCustomerId(String merchantId, UUID customerId);

    boolean existsByMerchantIdAndSourceKeyAndEntryType(String m, String s, String t);
}
