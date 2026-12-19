package com.posadvance.platform.membership.internal.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.util.Map;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "invitation", schema = "membership_schema")
@org.hibernate.annotations.SQLRestriction("target_domain = 'STORE'")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class StoreInvitation {

        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        @Column(name = "invitation_id", nullable = false)
        @EqualsAndHashCode.Include
        private String invitationId;

        @Column(name = "target_id", nullable = false, updatable = false)
        private String storeId;

        @Column(name = "target_domain", nullable = false, updatable = false, length = 10)
        private String targetDomain;

        @Column(name = "membership_type", nullable = false, updatable = false, length = 30)
        private String membershipType;

        @Column(name = "working_scope")
        private String workingScope;

        @Column(name = "accepted_working_id")
        private String acceptedWorkingId;

        @Column(name = "working_start")
        private LocalDate workingStart;

        @Column(name = "working_end")
        private LocalDate workingEnd;

        @Column(name = "working_time_zone", length = 64)
        private String workingTimeZone;

        @PrePersist
        void pinDomain() {
            targetDomain = "STORE";
            membershipType = "STORE_STAFF";
            workingScope = "STORE";
        }

        @Column(name = "store_code")
        private String storeCode;

        @Column(name = "binding_version")
        private Long bindingVersion;

        @Column(name = "email", nullable = false, columnDefinition = "text")
        private String email;

        // Số điện thoại tùy chọn của người được mời, dùng chung cột với Staff.
        @Column(name = "phone", length = 40)
        private String phone;

        // Mốc gửi/gửi lại gần nhất để áp cooldown resend 5 phút.
        @Column(name = "last_sent_at")
        private Instant lastSentAt;

        @Column(name = "token_hash")
        private String tokenHash;
        @Column(name = "generation", nullable = false, columnDefinition = "text") private String generation;
        @Column(name = "first_name", nullable = false, length = 120) private String firstName;
        @Column(name = "last_name", nullable = false, length = 120) private String lastName;
        @Column(name = "issuer_subject", nullable = false, updatable = false, columnDefinition = "text") private String issuerUserId;

        @JdbcTypeCode(SqlTypes.JSON)
        @Column(name = "role_proposal", nullable = false, columnDefinition = "jsonb")
        private Map<String, Long> roleProposal;

        @Column(name = "status", nullable = false, length = 30)
        private String status;

        @Column(name = "expires_at", nullable = false)
        private Instant expiresAt;

        @Column(name = "invited_by", nullable = false)
        private String invitedBy;

        @Column(name = "invited_by_domain", nullable = false, updatable = false, length = 30)
        private String invitedByDomain;

        @Column(name = "accepted_store_assignment_id")
        private String acceptedMembershipId;
        @Column(name = "accepted_membership_id")
        private String canonicalRecipientId;

        @Column(name = "accepted_at")
        private Instant acceptedAt;

        @Column(name = "approval_request_id")
        private String approvalRequestId;
        @Column(name = "proposal_hash", columnDefinition = "text")
        private String proposalHash;
        @Column(name = "binding_id")
        private String bindingId;

        @CreationTimestamp
        @Column(name = "created_at", nullable = false, updatable = false)
        private Instant createdAt;

        @Version
        @Column(name = "version", nullable = false)
        private Long version;
}
