package com.posadvance.platform.finance.internal.money;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repository MoneyMovement — mọi truy vấn đều kèm merchantId để giữ tenant isolation. */
public interface MoneyMovementRepository extends JpaRepository<MoneyMovement, UUID> {
    @Query("select m.accountId from MoneyMovement m where m.merchantId = :merchantId and m.sourceKey = :sourceKey")
    Optional<UUID> findAccountIdByMerchantIdAndSourceKey(
            @Param("merchantId") String merchantId, @Param("sourceKey") String sourceKey);

    Optional<MoneyMovement> findByMerchantIdAndSourceKey(String merchantId, String sourceKey);
    List<MoneyMovement> findByMerchantIdAndAccountIdOrderByOccurredAtDesc(String merchantId, UUID accountId);
}
