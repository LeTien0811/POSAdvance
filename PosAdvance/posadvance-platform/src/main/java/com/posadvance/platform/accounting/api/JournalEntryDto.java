package com.posadvance.platform.accounting.api;

import com.posadvance.platform.accounting.internal.enums.JournalEntryStatus;
import com.posadvance.platform.accounting.internal.enums.JournalEntryType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JournalEntryDto {
    private UUID id;
    private String merchantId;
    private String storeId;
    private String entryNumber;
    private JournalEntryType entryType;
    private JournalEntryStatus status;
    private LocalDate entryDate;
    private LocalDate postingDate;
    private UUID fiscalYearId;
    private UUID accountingPeriodId;
    private BigDecimal totalDebit;
    private BigDecimal totalCredit;
    private String currencyCode;
    private String businessPostingKey;
    private String sourceModule;
    private String sourceDocumentType;
    private String sourceDocumentId;
    private String sourceEventId;
    private String correlationId;
    private String description;
    private UUID reversedByEntryId;
    private OffsetDateTime postedAt;
    private String postedBy;
    private OffsetDateTime createdAt;
    private String createdBy;
    private List<JournalLineDto> lines;
}
