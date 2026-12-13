package com.posadvance.platform.accounting.internal.entity;

import com.posadvance.platform.accounting.internal.enums.JournalEntryStatus;
import com.posadvance.platform.accounting.internal.enums.JournalEntryType;
import com.posadvance.platform.accounting.internal.exception.InvalidJournalStateException;
import com.posadvance.platform.accounting.internal.exception.UnbalancedJournalException;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "journal_entries", schema = "accounting_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JournalEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", nullable = false, length = 50)
    private String merchantId;

    @Column(name = "store_id", length = 50)
    private String storeId;

    @Column(name = "entry_number", nullable = false, length = 100)
    private String entryNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 50)
    private JournalEntryType entryType = JournalEntryType.STANDARD;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    private JournalEntryStatus status = JournalEntryStatus.DRAFT;

    @Column(name = "entry_date", nullable = false)
    private LocalDate entryDate;

    @Column(name = "posting_date", nullable = false)
    private LocalDate postingDate;

    @Column(name = "fiscal_year_id", nullable = false)
    private UUID fiscalYearId;

    @Column(name = "accounting_period_id", nullable = false)
    private UUID accountingPeriodId;

    @Column(name = "total_debit", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalDebit = BigDecimal.ZERO;

    @Column(name = "total_credit", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalCredit = BigDecimal.ZERO;

    @Column(name = "currency_code", nullable = false, length = 10)
    private String currencyCode = "VND";

    @Column(name = "business_posting_key", length = 150)
    private String businessPostingKey;

    @Column(name = "source_module", length = 50)
    private String sourceModule;

    @Column(name = "source_document_type", length = 50)
    private String sourceDocumentType;

    @Column(name = "source_document_id", length = 100)
    private String sourceDocumentId;

    @Column(name = "source_event_id", length = 100)
    private String sourceEventId;

    @Column(name = "correlation_id", length = 100)
    private String correlationId;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "reversed_by_entry_id")
    private UUID reversedByEntryId;

    @Column(name = "posted_at")
    private OffsetDateTime postedAt;

    @Column(name = "posted_by", length = 100)
    private String postedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    @OneToMany(mappedBy = "journalEntry", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("lineNumber ASC")
    private List<JournalLine> lines = new ArrayList<>();

    public JournalEntry(String merchantId, String storeId, String entryNumber, 
                        JournalEntryType entryType, LocalDate entryDate, LocalDate postingDate,
                        UUID fiscalYearId, UUID accountingPeriodId, String businessPostingKey,
                        String sourceModule, String sourceDocumentType, String sourceDocumentId,
                        String sourceEventId, String correlationId, String description,
                        String createdBy) {
        this.merchantId = merchantId;
        this.storeId = storeId;
        this.entryNumber = entryNumber;
        this.entryType = entryType != null ? entryType : JournalEntryType.STANDARD;
        this.status = JournalEntryStatus.DRAFT;
        this.entryDate = entryDate != null ? entryDate : LocalDate.now();
        this.postingDate = postingDate != null ? postingDate : LocalDate.now();
        this.fiscalYearId = fiscalYearId;
        this.accountingPeriodId = accountingPeriodId;
        this.businessPostingKey = businessPostingKey;
        this.sourceModule = sourceModule;
        this.sourceDocumentType = sourceDocumentType;
        this.sourceDocumentId = sourceDocumentId;
        this.sourceEventId = sourceEventId;
        this.correlationId = correlationId;
        this.description = description;
        this.currencyCode = "VND";
        this.totalDebit = BigDecimal.ZERO;
        this.totalCredit = BigDecimal.ZERO;
        this.createdBy = createdBy;
        this.createdAt = OffsetDateTime.now();
        this.updatedAt = OffsetDateTime.now();
    }

    public List<JournalLine> getLines() {
        return Collections.unmodifiableList(lines);
    }

    public void addLine(UUID accountId, BigDecimal debit, BigDecimal credit, String description, String partnerId) {
        if (status == JournalEntryStatus.POSTED || status == JournalEntryStatus.REVERSED) {
            throw new InvalidJournalStateException("Cannot add line to a POSTED or REVERSED journal entry");
        }
        int nextLineNumber = lines.size() + 1;
        JournalLine line = new JournalLine(this, this.merchantId, nextLineNumber, accountId, debit, credit, this.currencyCode, description, partnerId);
        this.lines.add(line);
        recalculateTotals();
    }

    public void recalculateTotals() {
        BigDecimal sumDebit = BigDecimal.ZERO;
        BigDecimal sumCredit = BigDecimal.ZERO;
        for (JournalLine line : lines) {
            sumDebit = sumDebit.add(line.getDebitAmount());
            sumCredit = sumCredit.add(line.getCreditAmount());
        }
        this.totalDebit = sumDebit;
        this.totalCredit = sumCredit;
    }

    public void validate() {
        if (status == JournalEntryStatus.POSTED || status == JournalEntryStatus.REVERSED) {
            throw new InvalidJournalStateException("Journal is already " + status);
        }
        if (lines.size() < 2) {
            throw new UnbalancedJournalException("Journal entry must have at least 2 lines");
        }
        recalculateTotals();
        if (totalDebit.compareTo(totalCredit) != 0) {
            throw new UnbalancedJournalException(totalDebit, totalCredit);
        }
        this.status = JournalEntryStatus.VALIDATED;
        this.updatedAt = OffsetDateTime.now();
    }

    public void post(String actorId) {
        if (status == JournalEntryStatus.POSTED) {
            return; // idempotent
        }
        if (status == JournalEntryStatus.REVERSED) {
            throw new InvalidJournalStateException("Cannot post a REVERSED journal entry");
        }
        validate();
        this.status = JournalEntryStatus.POSTED;
        this.postedAt = OffsetDateTime.now();
        this.postedBy = actorId;
        this.updatedAt = OffsetDateTime.now();
        this.updatedBy = actorId;
    }

    public void markReversed(UUID reversalEntryId, String actorId) {
        if (status != JournalEntryStatus.POSTED) {
            throw new InvalidJournalStateException("Only POSTED journal entries can be reversed. Current status: " + status);
        }
        this.status = JournalEntryStatus.REVERSED;
        this.reversedByEntryId = reversalEntryId;
        this.updatedAt = OffsetDateTime.now();
        this.updatedBy = actorId;
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = OffsetDateTime.now();
        if (updatedAt == null) updatedAt = OffsetDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }
}
