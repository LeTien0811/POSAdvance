package com.posadvance.platform.accounting.internal.entity;

import com.posadvance.platform.accounting.internal.enums.AccountingRegime;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "chart_of_accounts", schema = "accounting_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChartOfAccounts {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", length = 50)
    private String merchantId;

    @Column(name = "code", nullable = false, length = 50)
    private String code;

    @Column(name = "name", nullable = false)
    @Setter
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "regime", nullable = false, length = 50)
    private AccountingRegime regime = AccountingRegime.CIRCULAR_99;

    @Column(name = "is_system_standard", nullable = false)
    private boolean systemStandard = false;

    @Column(name = "is_active", nullable = false)
    @Setter
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public ChartOfAccounts(String merchantId, String code, String name, AccountingRegime regime, boolean systemStandard) {
        this.merchantId = merchantId;
        this.code = code;
        this.name = name;
        this.regime = regime != null ? regime : AccountingRegime.CIRCULAR_99;
        this.systemStandard = systemStandard;
        this.active = true;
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
