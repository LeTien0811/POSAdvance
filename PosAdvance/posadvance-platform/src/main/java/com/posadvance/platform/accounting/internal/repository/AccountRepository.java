package com.posadvance.platform.accounting.internal.repository;

import com.posadvance.platform.accounting.internal.entity.Account;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountRepository extends JpaRepository<Account, UUID> {
    Optional<Account> findByChartOfAccountsIdAndCode(UUID chartOfAccountsId, String code);
    Optional<Account> findByIdAndMerchantId(UUID id, String merchantId);
    Optional<Account> findByMerchantIdAndCode(String merchantId, String code);
    List<Account> findAllByChartOfAccountsId(UUID chartOfAccountsId);
    List<Account> findAllByMerchantId(String merchantId);
    List<Account> findAllByChartOfAccountsIdAndActiveTrue(UUID chartOfAccountsId);
}
