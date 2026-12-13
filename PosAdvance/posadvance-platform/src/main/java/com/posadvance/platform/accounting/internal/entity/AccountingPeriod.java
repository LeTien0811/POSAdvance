package com.posadvance.platform.accounting.internal.entity;

import com.posadvance.platform.accounting.internal.enums.PeriodLockStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "accounting_periods", schema = "accounting_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccountingPeriod {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", nullable = false, length = 50)
    private String merchantId;

    @Column(name = "store_id", length = 50)
    private String storeId;

    @Column(name = "fiscal_year_id", nullable = false)
    private UUID fiscalYearId;

    @Column(name = "period_number", nullable = false)
    private int periodNumber;

    @Column(name = "period_code", nullable = false, length = 50)
    private String periodCode;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "is_closed", nullable = false)
    @Setter
    private boolean closed = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "lock_status", nullable = false, length = 50)
    @Setter
    private PeriodLockStatus lockStatus = PeriodLockStatus.OPEN;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public AccountingPeriod(String merchantId, String storeId, UUID fiscalYearId, 
                            int periodNumber, String periodCode, LocalDate startDate, LocalDate endDate) {
        this.merchantId = merchantId;
        this.storeId = storeId;
        this.fiscalYearId = fiscalYearId;
        this.periodNumber = periodNumber;
        this.periodCode = periodCode;
        this.startDate = startDate;
        this.endDate = endDate;
        this.closed = false;
        this.lockStatus = PeriodLockStatus.OPEN;
        this.createdAt = OffsetDateTime.now();
        this.updatedAt = OffsetDateTime.now();
    }

    public boolean isOpen() {
        return !closed && lockStatus == PeriodLockStatus.OPEN;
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
