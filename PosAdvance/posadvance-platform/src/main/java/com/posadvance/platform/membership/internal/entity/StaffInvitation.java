package com.posadvance.platform.membership.internal.entity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.type.SqlTypes;

import com.posadvance.platform.membership.internal.enums.InvitationStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "invitation", schema = "membership_schema")
@SQLRestriction("target_domain = 'MERCHANT'")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StaffInvitation {

    @Id
    @Column(name = "invitation_id", nullable = false)
    private String invitationId;

    @Column(name = "target_id", nullable = false, updatable = false)
    private String merchantId;

    @Column(name = "target_domain", nullable = false, updatable = false, length = 10)
    @Builder.Default
    @Setter(AccessLevel.NONE)
    private String targetDomain = "MERCHANT";

    @Column(name = "invited_by_domain", nullable = false, updatable = false, length = 30)
    @Builder.Default
    private String invitedByDomain = "MERCHANT";

    @Column(name = "membership_type", nullable = false, updatable = false, length = 30)
    @Builder.Default
    private String membershipType = "MERCHANT_STAFF";

    @Column(name = "issuer_subject", nullable = false, updatable = false, columnDefinition = "text")
    private String issuerSubject;

    @Column(name = "email", nullable = false, columnDefinition = "text")
    private String email;

    @Column(name = "first_name", nullable = false, length = 120)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 120)
    private String lastName;

    @Column(name = "phone")
    private String phone;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "role_proposal", nullable = false, columnDefinition = "jsonb")
    private Map<String, Long> roleVersions;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "store_scope_proposal", columnDefinition = "jsonb")
    private List<String> storeIds;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private InvitationStatus status;

    @Column(name = "token_hash")
    private String tokenHash;

    @Column(name = "generation", nullable = false, columnDefinition = "text")
    private String generation;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "invited_by", nullable = false)
    private String invitedBy;

    @Column(name = "accepted_membership_id")
    private String canonicalRecipientId;

    @Column(name = "accepted_merchant_assignment_id")
    private String acceptedMerchantAssignmentId;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "accepted_identity_id")
    private String acceptedIdentityId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    // Mốc gửi/gửi lại gần nhất để áp cooldown resend 5 phút.
    @Column(name = "last_sent_at")
    private Instant lastSentAt;

    @Column(name = "delivery_status")
    private String deliveryStatus;

    @Column(name = "delivery_channel")
    private String deliveryChannel;

    @Column(name = "delivery_attempts")
    @Builder.Default
    private Integer deliveryAttempts = 0;

    @Column(name = "delivery_next_attempt_at")
    private Instant deliveryNextAttemptAt;

    @Column(name = "delivery_lease_until")
    private Instant deliveryLeaseUntil;

    @Column(name = "delivery_error_code")
    private String deliveryErrorCode;

    @Column(name = "working_scope")
    private String membershipScope;

    @Column(name = "accepted_working_id")
    private String acceptedWorkingId;

    @Column(name = "working_start")
    private LocalDate workingStart;

    @Column(name = "working_end")
    private LocalDate workingEnd;

    @Column(name = "working_time_zone", length = 64)
    private String workingTimeZone;

    @Column(name = "approval_request_id")
    private String approvalRequestId;

    @Column(name = "proposal_hash", columnDefinition = "text")
    private String approvedProposalHash;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @PrePersist
    void pinTarget() {
        targetDomain = "MERCHANT";
        membershipType = "MERCHANT_STAFF";
    }

    public int getDeliveryAttempts() {
        return deliveryAttempts == null ? 0 : deliveryAttempts;
    }

    public String getAcceptedMembershipId() {
        return acceptedWorkingId == null ? acceptedMerchantAssignmentId : acceptedWorkingId;
    }
}
