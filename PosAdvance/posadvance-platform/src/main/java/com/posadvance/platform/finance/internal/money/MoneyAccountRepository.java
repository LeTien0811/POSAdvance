package com.posadvance.platform.finance.internal.money;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repository MoneyAccount — mọi truy vấn đều kèm merchantId để giữ tenant isolation. */
public interface MoneyAccountRepository extends JpaRepository<MoneyAccount, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from MoneyAccount a where a.id = :id")
    Optional<MoneyAccount> findByIdForUpdate(@Param("id") UUID id);
    List<MoneyAccount> findByMerchantIdOrderByNameAsc(String merchantId);
    Optional<MoneyAccount> findByMerchantIdAndProviderAndProviderAccountRef(String merchantId, String provider, String providerAccountRef);
    boolean existsByMerchantIdAndStatus(String merchantId, String status);
}
