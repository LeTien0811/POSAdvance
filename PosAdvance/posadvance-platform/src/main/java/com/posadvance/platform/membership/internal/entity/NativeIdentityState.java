package com.posadvance.platform.membership.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Metadata đồng bộ Keycloak; Membership vẫn là nguồn trạng thái làm việc. */
@Entity
@Table(name = "native_identity_state", schema = "store_schema")
@Getter @Setter @NoArgsConstructor
public class NativeIdentityState {
    @Id private String keycloakUserId;
    @Column(nullable = false) private long revision;
    @Column(nullable = false) private boolean roleRequired;
    @Column(nullable = false) private long synchronizedRevision;
    @Column(nullable = false, length = 32) private String phase;
    private String leaseToken;
    private Instant leaseUntil;
    @Column(length = 128) private String operationReference;
    private Instant updatedAt;
    @Version private Long version;
}
