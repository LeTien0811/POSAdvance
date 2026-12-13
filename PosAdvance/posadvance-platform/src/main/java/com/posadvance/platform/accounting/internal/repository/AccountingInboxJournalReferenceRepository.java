package com.posadvance.platform.accounting.internal.repository;

import com.posadvance.platform.accounting.internal.entity.AccountingInboxJournalReference;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AccountingInboxJournalReferenceRepository
        extends JpaRepository<AccountingInboxJournalReference, UUID> {

    List<AccountingInboxJournalReference> findByInboxEventId(UUID inboxEventId);

    List<AccountingInboxJournalReference> findByJournalEntryId(UUID journalEntryId);
}
