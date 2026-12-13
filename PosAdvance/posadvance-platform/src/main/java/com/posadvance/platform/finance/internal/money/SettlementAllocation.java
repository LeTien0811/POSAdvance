package com.posadvance.platform.finance.internal.money;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Phân bổ một movement vào một obligation; unique cặp ngăn phân bổ trùng khi retry. */
@Entity
@Table(name = "settlement_allocations", schema = "finance_schema", uniqueConstraints = @UniqueConstraint(name = "uq_allocation_pair", columnNames = {"obligation_id","movement_id"}))
public class SettlementAllocation {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "merchant_id", nullable = false)
    private String merchantId;
    @Column(name = "obligation_id", nullable = false)
    private UUID obligationId;
    @Column(name = "movement_id", nullable = false)
    private UUID movementId;
    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;
    public UUID getId() { return id; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String v) { this.merchantId = v; }
    public UUID getObligationId() { return obligationId; }
    public void setObligationId(UUID v) { this.obligationId = v; }
    public UUID getMovementId() { return movementId; }
    public void setMovementId(UUID v) { this.movementId = v; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal v) { this.amount = v; }
}
