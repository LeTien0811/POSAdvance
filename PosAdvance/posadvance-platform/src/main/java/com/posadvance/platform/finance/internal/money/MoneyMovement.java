package com.posadvance.platform.finance.internal.money;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Biến động tiền bất biến. Unique (merchant_id, source_key) — sourceKey là định danh khoản thu dùng chung manual/Casso là khóa idempotent bền vững cho manual/Casso/concurrent callback. */
@Entity
@Table(name = "money_movements", schema = "finance_schema", uniqueConstraints = @UniqueConstraint(name = "uq_money_movement_source", columnNames = {"merchant_id","source_key"}))
public class MoneyMovement {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "merchant_id", nullable = false)
    private String merchantId;
    @Column(name = "account_id", nullable = false)
    private UUID accountId;
    @Column(name = "direction", nullable = false)
    private String direction;
    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;
    @Column(name = "currency", nullable = false)
    private String currency;
    @Column(name = "source_type", nullable = false)
    private String sourceType;
    @Column(name = "source_key", nullable = false)
    private String sourceKey;
    @Column(name = "reference")
    private String reference;
    @Column(name = "status", nullable = false)
    private String status;
    @Column(name = "requested_obligation_id", updatable = false)
    private UUID requestedObligationId;
    @Column(name = "transfer_group_id")
    private UUID transferGroupId;
    @Column(name = "actor_membership_id")
    private String actorMembershipId;
    @Column(name = "note")
    private String note;
    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;
    public UUID getId() { return id; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String v) { this.merchantId = v; }
    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID v) { this.accountId = v; }
    public String getDirection() { return direction; }
    public void setDirection(String v) { this.direction = v; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal v) { this.amount = v; }
    public String getCurrency() { return currency; }
    public void setCurrency(String v) { this.currency = v; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String v) { this.sourceType = v; }
    public String getSourceKey() { return sourceKey; }
    public void setSourceKey(String v) { this.sourceKey = v; }
    public String getReference() { return reference; }
    public void setReference(String v) { this.reference = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public UUID getRequestedObligationId() { return requestedObligationId; }
    public void setRequestedObligationId(UUID value) { this.requestedObligationId = value; }
    public UUID getTransferGroupId() { return transferGroupId; }
    public void setTransferGroupId(UUID v) { this.transferGroupId = v; }
    public String getActorMembershipId() { return actorMembershipId; }
    public void setActorMembershipId(String v) { this.actorMembershipId = v; }
    public String getNote() { return note; }
    public void setNote(String v) { this.note = v; }
    public Instant getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Instant v) { this.occurredAt = v; }
}
