package com.posadvance.platform.merchant.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/**
 * Organizational binding, distinct from a Merchant Staff assignment and native
 * Store membership.
 */
@Entity
@Table(name = "merchant_store_assignments", schema = "merchants_schema")
@Getter
@Setter
@NoArgsConstructor
public class MerchantStoreAssignment {
    @Id
    private String assignmentId;
    @Column(nullable = false, updatable = false)
    private String merchantId;
    @Column(nullable = false, updatable = false)
    private String storeId;
    @Column(nullable = false)
    private String status;
    @Column(nullable = false, updatable = false)
    private String assignedBy;
    @Column(nullable = false, updatable = false)
    private String assignedByDomain;
    @Column(nullable = false, updatable = false)
    private Instant assignedAt;
    private Instant revokedAt;
    @Version
    private Long version;
}
