package com.posadvance.platform.accounting.internal.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "accounting_inbox_journal_references", schema = "accounting_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccountingInboxJournalReference {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "inbox_event_id", nullable = false)
    private UUID inboxEventId;

    @Column(name = "journal_entry_id", nullable = false)
    private UUID journalEntryId;

    @Column(name = "posting_purpose", nullable = false, length = 100)
    private String postingPurpose = "PRIMARY";

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    public AccountingInboxJournalReference(UUID inboxEventId, UUID journalEntryId, String postingPurpose) {
        this.inboxEventId = inboxEventId;
        this.journalEntryId = journalEntryId;
        this.postingPurpose = postingPurpose != null ? postingPurpose : "PRIMARY";
        this.createdAt = OffsetDateTime.now();
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = OffsetDateTime.now();
    }
}

