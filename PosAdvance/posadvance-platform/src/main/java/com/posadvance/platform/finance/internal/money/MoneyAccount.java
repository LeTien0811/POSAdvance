package com.posadvance.platform.finance.internal.money;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Tài khoản tiền CASH/BANK/E_WALLET/OTHER thuộc Store hoặc Merchant (DEC-11). Số dư dùng chung một balance, chỉ confirm service được cập nhật qua movement — không sửa số dư trực tiếp. */
@Entity
@Table(name = "money_accounts", schema = "finance_schema")
public class MoneyAccount {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "merchant_id", nullable = false)
    private String merchantId;
    @Column(name = "store_id")
    private String storeId;
    @Column(name = "account_type", nullable = false)
    private String accountType;
    @Column(name = "name", nullable = false)
    private String name;
    @Column(name = "currency", nullable = false)
    private String currency;
    @Column(name = "provider")
    private String provider;
    @Column(name = "provider_account_ref")
    private String providerAccountRef;
    @Column(name = "status", nullable = false)
    private String status;
    @Column(name = "balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;
    @Column(name = "version", nullable = false)
    private long version;
    @Version
    private long lockVersion;
    public UUID getId() { return id; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String v) { this.merchantId = v; }
    public String getStoreId() { return storeId; }
    public void setStoreId(String v) { this.storeId = v; }
    public String getAccountType() { return accountType; }
    public void setAccountType(String v) { this.accountType = v; }
    public String getName() { return name; }
    public void setName(String v) { this.name = v; }
    public String getCurrency() { return currency; }
    public void setCurrency(String v) { this.currency = v; }
    public String getProvider() { return provider; }
    public void setProvider(String v) { this.provider = v; }
    public String getProviderAccountRef() { return providerAccountRef; }
    public void setProviderAccountRef(String v) { this.providerAccountRef = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public BigDecimal getBalance() { return balance; }
    public void setBalance(BigDecimal v) { this.balance = v; }
    public long getVersion() { return version; }
    public void setVersion(long v) { this.version = v; }
}
