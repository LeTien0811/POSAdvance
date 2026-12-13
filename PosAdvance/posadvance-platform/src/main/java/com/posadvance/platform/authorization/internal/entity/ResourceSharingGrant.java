package com.posadvance.platform.authorization.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "resource_sharing_grants", schema = "authorization_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ResourceSharingGrant {

    @Id
    @Column(name = "grant_id", length = 255)
    private String grantId;

    @Column(name = "resource_type", nullable = false, length = 32)
    private String resourceType; // CATEGORY, PRODUCT, PRICEBOOK

    @Column(name = "resource_id", nullable = false, length = 255)
    private String resourceId;

    @Column(name = "owner_scope", nullable = false, length = 16)
    private String ownerScope; // SYSTEM, MERCHANT, STORE

    @Column(name = "owner_id", nullable = false, length = 255)
    private String ownerId;

    @Column(name = "target_scope", nullable = false, length = 16)
    private String targetScope; // ALL, MERCHANT, STORE

    @Column(name = "target_id", length = 255)
    private String targetId;

    @Column(name = "allowed_actions", nullable = false, length = 255)
    private String allowedActions; // e.g. "DISCOVER,VIEW,ADOPT,SUBSCRIBE_SYNC"

    @Column(name = "status", nullable = false, length = 16)
    @Builder.Default
    private String status = "ACTIVE"; // ACTIVE, REVOKED

    @Column(name = "valid_from", nullable = false)
    @Builder.Default
    private LocalDateTime validFrom = LocalDateTime.now();

    @Column(name = "valid_until")
    private LocalDateTime validUntil;

    @Column(name = "created_by", nullable = false, length = 255)
    private String createdBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Long version = 0L;
}
