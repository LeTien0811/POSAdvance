package com.posadvance.platform.finance.internal.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.UUID;

/**
 * Durable record for Payment Exceptions (e.g. Late Payment on Cancelled Orders,
 * Amount Mismatches, Unmatched Payments, Missing Payment Evidences).
 * Enables enterprise reconciliation lifecycle: OPEN -> IN_REVIEW -> RESOLVED.
 */
@Entity
@Table(name = "payment_audit_exceptions", schema = "finance_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentAuditException {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "payment_transaction_id")
    private UUID paymentTransactionId;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "provider_reference")
    private Long providerReference;

    @Column(name = "amount", nullable = false)
    private BigDecimal amount;

    @Column(name = "exception_type", nullable = false)
    private String exceptionType;

    @Column(name = "resolution_status", nullable = false)
    @Builder.Default
    private String resolutionStatus = "OPEN";

    @Column(name = "detected_at", nullable = false)
    @Builder.Default
    private Timestamp detectedAt = new Timestamp(System.currentTimeMillis());

    @Column(name = "resolution_actor")
    private String resolutionActor;

    @Column(name = "resolved_at")
    private Timestamp resolvedAt;

    @Column(name = "audit_note")
    private String auditNote;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Timestamp createdAt = new Timestamp(System.currentTimeMillis());

    @Column(name = "updated_at", nullable = false)
    @Builder.Default
    private Timestamp updatedAt = new Timestamp(System.currentTimeMillis());
}

