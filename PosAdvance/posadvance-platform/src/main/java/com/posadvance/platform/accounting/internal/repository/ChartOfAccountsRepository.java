package com.posadvance.platform.accounting.internal.repository;

import com.posadvance.platform.accounting.internal.entity.ChartOfAccounts;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ChartOfAccountsRepository extends JpaRepository<ChartOfAccounts, UUID> {
    Optional<ChartOfAccounts> findByMerchantIdAndCode(String merchantId, String code);
    Optional<ChartOfAccounts> findBySystemStandardTrue();
    Optional<ChartOfAccounts> findByMerchantId(String merchantId);
}
