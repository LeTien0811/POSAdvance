package com.posadvance.platform.accounting.internal.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "journal_lines", schema = "accounting_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JournalLine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "journal_entry_id", nullable = false)
    private JournalEntry journalEntry;

    @Column(name = "merchant_id", nullable = false, length = 50)
    private String merchantId;

    @Column(name = "line_number", nullable = false)
    private int lineNumber;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "debit_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal debitAmount = BigDecimal.ZERO;

    @Column(name = "credit_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal creditAmount = BigDecimal.ZERO;

    @Column(name = "currency_code", nullable = false, length = 10)
    private String currencyCode = "VND";

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "partner_id", length = 100)
    private String partnerId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    public JournalLine(JournalEntry journalEntry, String merchantId, int lineNumber, UUID accountId,
                       BigDecimal debitAmount, BigDecimal creditAmount, String currencyCode,
                       String description, String partnerId) {
        this.journalEntry = journalEntry;
        this.merchantId = merchantId;
        this.lineNumber = lineNumber;
        this.accountId = accountId;
        this.debitAmount = debitAmount != null ? debitAmount : BigDecimal.ZERO;
        this.creditAmount = creditAmount != null ? creditAmount : BigDecimal.ZERO;
        this.currencyCode = currencyCode != null ? currencyCode : "VND";
        this.description = description;
        this.partnerId = partnerId;
        this.createdAt = OffsetDateTime.now();
        validateLine();
    }

    private void validateLine() {
        if (debitAmount.compareTo(BigDecimal.ZERO) < 0 || creditAmount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Debit and credit amounts must be non-negative");
        }
        if (debitAmount.compareTo(BigDecimal.ZERO) > 0 && creditAmount.compareTo(BigDecimal.ZERO) > 0) {
            throw new IllegalArgumentException("A journal line cannot have both debit and credit amounts");
        }
        if (debitAmount.compareTo(BigDecimal.ZERO) == 0 && creditAmount.compareTo(BigDecimal.ZERO) == 0) {
            throw new IllegalArgumentException("A journal line must have either debit or credit amount greater than zero");
        }
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = OffsetDateTime.now();
        validateLine();
    }
}
