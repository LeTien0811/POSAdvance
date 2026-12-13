package com.posadvance.platform.admin.internal.persistence.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Getter
@Setter
@Table(name = "support_access_request", schema = "admin_schema")
public class SupportAccessRequestEntity {
    @Id
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;
    @Column(name = "target_merchant_id", nullable = false, length = 128)
    private String targetMerchantId;
    @Column(name = "action", nullable = false, length = 64)
    private String action;
    @Column(name = "purpose", nullable = false, length = 500)
    private String purpose;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "status", nullable = false, length = 20)
    private String status;
    @Column(name = "requester_user_id", nullable = false, length = 128, updatable = false)
    private String requesterUserId;
    @Column(name = "requester_membership_id", nullable = false, updatable = false)
    private UUID requesterMembershipId;
    @Column(name = "reviewer_user_id", length = 128)
    private String reviewerUserId;
    @Column(name = "decision_reason", length = 500)
    private String decisionReason;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "decided_at")
    private Instant decidedAt;
    @Version
    @Column(name = "revision", nullable = false)
    private long revision;

}
