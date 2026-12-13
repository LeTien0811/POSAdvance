package com.posadvance.platform.accounting.internal.entity;

import com.posadvance.platform.accounting.internal.enums.AccountingRegime;
import com.posadvance.platform.accounting.internal.enums.VatCalculationMethod;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "accounting_configs", schema = "accounting_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccountingConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", nullable = false, unique = true, length = 50)
    private String merchantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "accounting_regime", nullable = false, length = 50)
    @Setter
    private AccountingRegime accountingRegime = AccountingRegime.CIRCULAR_99;

    @Enumerated(EnumType.STRING)
    @Column(name = "vat_calculation_method", nullable = false, length = 50)
    @Setter
    private VatCalculationMethod vatCalculationMethod = VatCalculationMethod.UNCONFIGURED;

    @Column(name = "fiscal_year_start_month", nullable = false)
    @Setter
    private int fiscalYearStartMonth = 1;

    @Column(name = "currency_code", nullable = false, length = 10)
    @Setter
    private String currencyCode = "VND";

    @Column(name = "auto_post_standard_journals", nullable = false)
    @Setter
    private boolean autoPostStandardJournals = false;

    @Column(name = "is_active", nullable = false)
    @Setter
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public AccountingConfig(String merchantId, AccountingRegime regime, VatCalculationMethod vatMethod) {
        this.merchantId = merchantId;
        this.accountingRegime = regime != null ? regime : AccountingRegime.CIRCULAR_99;
        this.vatCalculationMethod = vatMethod != null ? vatMethod : VatCalculationMethod.UNCONFIGURED;
        this.fiscalYearStartMonth = 1;
        this.currencyCode = "VND";
        this.active = true;
        this.autoPostStandardJournals = false;
        this.createdAt = OffsetDateTime.now();
        this.updatedAt = OffsetDateTime.now();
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
