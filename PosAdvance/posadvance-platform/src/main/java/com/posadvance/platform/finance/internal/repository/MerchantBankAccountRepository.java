package com.posadvance.platform.finance.internal.repository;

import com.posadvance.platform.finance.internal.entity.MerchantBankAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MerchantBankAccountRepository extends JpaRepository<MerchantBankAccount, UUID> {

    Optional<MerchantBankAccount> findByStoreId(String storeId);

    List<MerchantBankAccount> findByStoreIdIn(Collection<String> storeIds);

    default Optional<MerchantBankAccount> findByStoreID(String storeID) {
        return findByStoreId(storeID);
    }
}
