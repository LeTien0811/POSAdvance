package com.posadvance.platform.accounting.internal.repository;

import com.posadvance.platform.accounting.internal.entity.JournalEntry;
import com.posadvance.platform.accounting.internal.enums.JournalEntryStatus;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Repository chỉ đọc cho WP-08: luôn lọc theo merchantId của WorkingContext. */
@Repository
public interface JournalEntryReadRepository extends JpaRepository<JournalEntry, UUID> {

    @Query("""
            SELECT j FROM JournalEntry j
            WHERE j.merchantId = :merchantId
              AND (:status IS NULL OR j.status = :status)
              AND (:fromDate IS NULL OR j.entryDate >= :fromDate)
              AND (:toDate IS NULL OR j.entryDate <= :toDate)
            ORDER BY j.entryDate DESC, j.entryNumber DESC
            """)
    Page<JournalEntry> search(@Param("merchantId") String merchantId,
                              @Param("status") JournalEntryStatus status,
                              @Param("fromDate") LocalDate fromDate,
                              @Param("toDate") LocalDate toDate,
                              Pageable pageable);

    @EntityGraph(attributePaths = {"lines"})
    Optional<JournalEntry> findByIdAndMerchantId(UUID id, String merchantId);
}
