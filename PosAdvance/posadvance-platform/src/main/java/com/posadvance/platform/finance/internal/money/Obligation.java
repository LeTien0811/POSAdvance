package com.posadvance.platform.finance.internal.money;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Nghĩa vụ phải thu/trả có nguồn chứng minh (order, debt, expense...). Settlement allocation bị chặn bởi tổng nghĩa vụ. */
@Entity
@Table(name = "obligations", schema = "finance_schema", uniqueConstraints = @UniqueConstraint(name = "uq_obligation_source", columnNames = {"merchant_id","source_type","source_id"}))
public class Obligation {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "merchant_id", nullable = false)
    private String merchantId;
    @Column(name = "store_id")
    private String storeId;
    @Column(name = "source_type", nullable = false)
    private String sourceType;
    @Column(name = "source_id", nullable = false)
    private String sourceId;
    @Column(name = "currency", nullable = false)
    private String currency;
    @Column(name = "total_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal totalAmount;
    @Column(name = "settled_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal settledAmount;
    @Column(name = "status", nullable = false)
    private String status;
    @Version
    private long lockVersion;
    public UUID getId() { return id; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String v) { this.merchantId = v; }
    public String getStoreId() { return storeId; }
    public void setStoreId(String v) { this.storeId = v; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String v) { this.sourceType = v; }
    public String getSourceId() { return sourceId; }
    public void setSourceId(String v) { this.sourceId = v; }
    public String getCurrency() { return currency; }
    public void setCurrency(String v) { this.currency = v; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public void setTotalAmount(BigDecimal v) { this.totalAmount = v; }
    public BigDecimal getSettledAmount() { return settledAmount; }
    public void setSettledAmount(BigDecimal v) { this.settledAmount = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
}
