package com.posadvance.platform.accounting.internal.repository;

import com.posadvance.platform.accounting.internal.entity.JournalEntry;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface JournalEntryRepository extends JpaRepository<JournalEntry, UUID> {

    Optional<JournalEntry> findByMerchantIdAndEntryNumber(String merchantId, String entryNumber);

    @EntityGraph(attributePaths = {"lines"})
    Optional<JournalEntry> findByMerchantIdAndBusinessPostingKey(String merchantId, String businessPostingKey);

    boolean existsByMerchantIdAndBusinessPostingKey(String merchantId, String businessPostingKey);

    @Override
    @EntityGraph(attributePaths = {"lines"})
    Optional<JournalEntry> findById(UUID id);

    @EntityGraph(attributePaths = {"lines"})
    Optional<JournalEntry> findByIdAndMerchantId(UUID id, String merchantId);

    @EntityGraph(attributePaths = {"lines"})
    List<JournalEntry> findByMerchantId(String merchantId);

    @Query("SELECT DISTINCT j FROM JournalEntry j LEFT JOIN FETCH j.lines WHERE j.merchantId = :merchantId")
    List<JournalEntry> findByMerchantIdWithLines(@Param("merchantId") String merchantId);

    @Query("SELECT j FROM JournalEntry j LEFT JOIN FETCH j.lines WHERE j.id = :id")
    Optional<JournalEntry> findByIdWithLines(@Param("id") UUID id);
}
