package com.posadvance.platform.accounting.internal.entity;

import com.posadvance.platform.accounting.internal.enums.AccountCategory;
import com.posadvance.platform.accounting.internal.enums.AccountNature;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "accounts", schema = "accounting_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "chart_of_accounts_id", nullable = false)
    private UUID chartOfAccountsId;

    @Column(name = "merchant_id", length = 50)
    private String merchantId;

    @Column(name = "code", nullable = false, length = 50)
    private String code;

    @Column(name = "name", nullable = false)
    @Setter
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 50)
    private AccountCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "nature", nullable = false, length = 50)
    private AccountNature nature;

    @Column(name = "parent_code", length = 50)
    private String parentCode;

    @Column(name = "account_level", nullable = false)
    private int accountLevel = 1;

    @Column(name = "is_postable", nullable = false)
    @Setter
    private boolean postable = true;

    @Column(name = "is_active", nullable = false)
    @Setter
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public Account(UUID chartOfAccountsId, String merchantId, String code, String name, 
                   AccountCategory category, AccountNature nature, String parentCode, 
                   int accountLevel, boolean postable) {
        this.chartOfAccountsId = chartOfAccountsId;
        this.merchantId = merchantId;
        this.code = code;
        this.name = name;
        this.category = category;
        this.nature = nature;
        this.parentCode = parentCode;
        this.accountLevel = accountLevel;
        this.postable = postable;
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
