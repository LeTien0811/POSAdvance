package com.posadvance.platform.IdentityProvisioning.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/**
 * Durable transport evidence; never a business Membership or permission
 * replica.
 */
@Entity
@Table(schema = "identity_provisioning_schema", name = "native_store_identity_attempt")
@Getter
@Setter
@NoArgsConstructor
public class NativeIdentityAttempt {
    @Id
    private String operationId;
    @Column(nullable = false, updatable = false)
    private String keycloakUserId;
    @Column(nullable = false, updatable = false)
    private long sourceRevision;
    @Column(nullable = false, updatable = false)
    private String leaseToken;
    @Column(nullable = false, updatable = false)
    private boolean roleRequired;
    @Column(nullable = false, length = 32)
    private String phase;
    @Column(nullable = false)
    private boolean mutationCompleted;
    private Boolean observedPresent;
    private Instant providerCompletedAt;
    @Column(nullable = false, updatable = false)
    private Instant createdAt;
    private Instant updatedAt;
    @Version
    private Long version;
}
