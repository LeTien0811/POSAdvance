package com.posadvance.platform.finance.internal.money;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repository Obligation — mọi truy vấn đều kèm merchantId để giữ tenant isolation. */
public interface ObligationRepository extends JpaRepository<Obligation, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Obligation o where o.id = :id")
    Optional<Obligation> findByIdForUpdate(@Param("id") UUID id);
    boolean existsByMerchantIdAndStatusIn(String merchantId, java.util.Collection<String> statuses);
    /** Khóa idempotency theo nguồn: duy nhất nhờ uq_obligation_source. */
    Optional<Obligation> findByMerchantIdAndSourceTypeAndSourceId(
            String merchantId, String sourceType, String sourceId);
}
