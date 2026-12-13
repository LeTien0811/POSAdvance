package com.posadvance.platform.finance.internal.money;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Mục đối soát: chuyển khoản thật thứ hai, overpayment, mismatch, unknown provider — giữ lại để xử lý, không xóa/không tự coi FAILED. */
@Entity
@Table(name = "reconcile_items", schema = "finance_schema")
public class ReconcileItem {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "merchant_id", nullable = false)
    private String merchantId;
    @Column(name = "movement_id")
    private UUID movementId;
    @Column(name = "manual_source_key", updatable = false)
    private String manualSourceKey;
    @Column(name = "manual_payload_hash", length = 64, updatable = false)
    private String manualPayloadHash;
    @Column(name = "reason", nullable = false)
    private String reason;
    @Column(name = "detail")
    private String detail;
    @Column(name = "status", nullable = false)
    private String status;
    @Column(name = "excess_amount", precision = 19, scale = 2)
    private BigDecimal excessAmount;
    public UUID getId() { return id; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String v) { this.merchantId = v; }
    public UUID getMovementId() { return movementId; }
    public void setMovementId(UUID v) { this.movementId = v; }
    public String getManualSourceKey() { return manualSourceKey; }
    public void setManualSourceKey(String manualSourceKey) { this.manualSourceKey = manualSourceKey; }
    public String getManualPayloadHash() { return manualPayloadHash; }
    public void setManualPayloadHash(String manualPayloadHash) { this.manualPayloadHash = manualPayloadHash; }
    public String getReason() { return reason; }
    public void setReason(String v) { this.reason = v; }
    public String getDetail() { return detail; }
    public void setDetail(String v) { this.detail = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v; }
    public BigDecimal getExcessAmount() { return excessAmount; }
    public void setExcessAmount(BigDecimal v) { this.excessAmount = v; }
}
