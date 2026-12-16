package com.posadvance.platform.loyalty.internal;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Bút toán ledger bất biến; unique (merchant, source_key, entry_type) chống ghi
 * trùng.
 */
@Entity
@Table(name = "loyalty_ledger_entries", schema = "loyalty_schema", uniqueConstraints = @UniqueConstraint(name = "uq_loyalty_source_type", columnNames = {
    "merchant_id", "source_key", "entry_type" }))
public class LoyaltyLedgerEntry {
  @Id
  private UUID id;
  @Column(name = "merchant_id", nullable = false, updatable = false)
  private String merchantId;
  @Column(name = "customer_id", nullable = false, updatable = false)
  private UUID customerId;
  @Column(name = "source_key", nullable = false, updatable = false)
  private String sourceKey;
  @Column(name = "entry_type", nullable = false, updatable = false)
  private String entryType;
  @Column(nullable = false, updatable = false)
  private long points;
  @Column(name = "fair_value_per_point", precision = 19, scale = 4, updatable = false)
  private BigDecimal fairValuePerPoint;
  @Column(name = "expires_at", updatable = false)
  private Instant expiresAt;
  private String reason;
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected LoyaltyLedgerEntry() {
  }

  public LoyaltyLedgerEntry(String merchantId, UUID customerId, String sourceKey, String entryType, long points,
      BigDecimal fairValuePerPoint, Instant expiresAt, String reason) {
    this.id = UUID.randomUUID();
    this.merchantId = merchantId;
    this.customerId = customerId;
    this.sourceKey = sourceKey;
    this.entryType = entryType;
    this.points = points;
    this.fairValuePerPoint = fairValuePerPoint;
    this.expiresAt = expiresAt;
    this.reason = reason;
    this.createdAt = Instant.now();
  }

  public String getSourceKeyForBalance() {
    return sourceKey;
  }

  public String getEntryType() {
    return entryType;
  }

  public long getPoints() {
    return points;
  }

  public UUID getCustomerId() {
    return customerId;
  }

  public Instant getExpiresAt() {
    return expiresAt;
  }

  public BigDecimal getFairValuePerPoint() {
    return fairValuePerPoint;
  }
}
