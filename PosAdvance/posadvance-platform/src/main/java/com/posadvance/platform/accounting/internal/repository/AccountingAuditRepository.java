package com.posadvance.platform.accounting.internal.repository;

import com.posadvance.platform.accounting.internal.entity.AccountingAudit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AccountingAuditRepository extends JpaRepository<AccountingAudit, UUID> {
    List<AccountingAudit> findAllByMerchantIdAndEntityId(String merchantId, String entityId);

    List<AccountingAudit> findAllByMerchantIdOrderByTimestampDesc(String merchantId);
}
