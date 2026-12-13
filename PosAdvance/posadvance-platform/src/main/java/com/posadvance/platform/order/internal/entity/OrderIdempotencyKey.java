package com.posadvance.platform.order.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(
    name = "order_idempotency_keys",
    schema = "order_schema",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_order_idempotency_key_merchant_op",
            columnNames = {"merchant_id", "operation_type", "idempotency_key"}
        )
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderIdempotencyKey {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "operation_type", nullable = false, length = 64)
    private String operationType;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "response_status", nullable = false)
    private Integer responseStatus;

    @Column(name = "response_payload", columnDefinition = "TEXT")
    private String responsePayload;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "status", length = 32, nullable = false)
    @Builder.Default
    private String status = "COMPLETED";

    @Column(name = "claim_token", length = 64)
    private String claimToken;

    @Column(name = "generation", nullable = false)
    @Builder.Default
    private Long generation = 1L;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}

