package com.posadvance.platform.accounting.internal.repository;

import com.posadvance.platform.accounting.internal.entity.AccountingConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AccountingConfigRepository extends JpaRepository<AccountingConfig, UUID> {
    Optional<AccountingConfig> findByMerchantId(String merchantId);

    boolean existsByMerchantId(String merchantId);
}
