package com.posadvance.platform.membership.internal.entity;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "member_merchant_assignment", schema = "membership_schema", indexes = {
        @Index(name = "idx_mma_membership_status", columnList = "member_id, working_status"),
        @Index(name = "idx_mma_merchant_status", columnList = "merchant_id, working_status")
})
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Getter
@Setter
public class MemberMerchantAssignment {

    public static final String PENDING = "PENDING";
    public static final String WORKING = "WORKING";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "member_merchant_assignment_id", nullable = false)
    private String memberMerchantAssignmentId;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "member_id", nullable = false, updatable = false)
    private String memberId;

    @Column(name = "membership_type", nullable = false)
    private String membershipType;

    @Column(name = "working_scope", nullable = false)
    private String workingScope;

    @Column(name = "working_status", nullable = false, length = 30)
    private String workingStatus;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "assigned_by", updatable = false, nullable = true)
    private String assignedBy;

    @Column(name = "invitation_id", updatable = false)
    private String invitationId;

    @Column(name = "first_activated_at")
    private Instant firstActivatedAt;

    @Column(name = "ended_at", nullable = true)
    private Instant endedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @PrePersist
    public void prePersist() {
        if (workingStatus == null || workingStatus.isBlank()) {
            workingStatus = PENDING;
        }
    }
}
