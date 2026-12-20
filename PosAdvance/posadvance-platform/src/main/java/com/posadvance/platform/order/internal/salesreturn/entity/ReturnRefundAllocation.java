package com.posadvance.platform.order.internal.salesreturn.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 6A-5b (V5_153): mot dong phan bo hoan tien theo phan thanh toan goc.
 * original_method la phuong thuc khach da thanh toan; refund_method la
 * kenh quyet toan thuc te (DEBT_ADJUSTMENT/CASH/MANUAL_BANK_TRANSFER).
 * Quan ly doi chuyen khoan goc sang tien mat thi refund_method=CASH kem
 * switch_reason + switch_evidence_reference bat buoc o service.
 */
@Entity
@Table(name = "return_refund_allocations", schema = "order_schema",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_return_refund_allocations_case_sequence",
                columnNames = {"return_case_id", "sequence_no"}),
        indexes = @Index(name = "idx_v5153_refund_allocation_case", columnList = "return_case_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnRefundAllocation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "return_case_id", nullable = false, updatable = false)
    private UUID returnCaseId;

    /** Null voi don cu khong co order_payment_allocations (mot phuong thuc lich su). */
    @Column(name = "order_payment_allocation_id", updatable = false)
    private UUID orderPaymentAllocationId;

    @Column(name = "sequence_no", nullable = false, updatable = false)
    private Integer sequenceNo;

    @Column(name = "original_method", nullable = false, length = 32, updatable = false)
    private String originalMethod;

    @Column(name = "refund_method", nullable = false, length = 32)
    private String refundMethod;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    /** PENDING / PENDING_DISBURSEMENT / SETTLED. */
    @Column(name = "status", nullable = false, length = 32)
    @Builder.Default
    private String status = "PENDING";

    @Column(name = "money_account_id")
    private UUID moneyAccountId;

    @Column(name = "external_reference", length = 128)
    private String externalReference;

    @Column(name = "refund_transaction_id")
    private UUID refundTransactionId;

    @Column(name = "shift_id")
    private UUID shiftId;

    @Column(name = "switch_reason", columnDefinition = "TEXT")
    private String switchReason;

    @Column(name = "switch_evidence_reference", length = 255)
    private String switchEvidenceReference;

    @Column(name = "settled_by")
    private String settledBy;

    @Column(name = "settled_at")
    private LocalDateTime settledAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version")
    private Long version;
}
