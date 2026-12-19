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

    // Mã tường minh thay phần Lombok sinh tự động để biên dịch ổn định.
    public NativeIdentityAttempt() {}
    public String getOperationId() { return operationId; }
    public void setOperationId(String operationId) { this.operationId = operationId; }
    public String getKeycloakUserId() { return keycloakUserId; }
    public void setKeycloakUserId(String keycloakUserId) { this.keycloakUserId = keycloakUserId; }
    public long getSourceRevision() { return sourceRevision; }
    public void setSourceRevision(long sourceRevision) { this.sourceRevision = sourceRevision; }
    public String getLeaseToken() { return leaseToken; }
    public void setLeaseToken(String leaseToken) { this.leaseToken = leaseToken; }
    public boolean isRoleRequired() { return roleRequired; }
    public void setRoleRequired(boolean roleRequired) { this.roleRequired = roleRequired; }
    public String getPhase() { return phase; }
    public void setPhase(String phase) { this.phase = phase; }
    public boolean isMutationCompleted() { return mutationCompleted; }
    public void setMutationCompleted(boolean mutationCompleted) { this.mutationCompleted = mutationCompleted; }
    public Boolean getObservedPresent() { return observedPresent; }
    public void setObservedPresent(Boolean observedPresent) { this.observedPresent = observedPresent; }
    public Instant getProviderCompletedAt() { return providerCompletedAt; }
    public void setProviderCompletedAt(Instant providerCompletedAt) { this.providerCompletedAt = providerCompletedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

}
