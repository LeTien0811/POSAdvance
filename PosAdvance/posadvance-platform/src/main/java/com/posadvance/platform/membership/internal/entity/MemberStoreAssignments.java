package com.posadvance.platform.membership.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;

@Entity
@Table(name = "store_membership_assignment", schema = "membership_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class MemberStoreAssignments {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "assignment_id", nullable = false)
    @EqualsAndHashCode.Include
    private String assignmentId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "membership_id", nullable = false, updatable = false)
    private String membershipId;

    @Column(name = "membership_type", nullable = false, length = 30)
    private String membershipType;

    // Phân biệt tuyển trực tiếp tại Store với phân công Store của Merchant Staff.
    @Column(name = "source_domain", length = 10, updatable = false)
    private String sourceDomain;

    @Column(name = "merchant_assignment_id", updatable = false)
    private String merchantAssignmentId;

    @Column(name = "working_status", nullable = false, length = 30)
    private String workingStatus;

    @Column(name = "assigned_by")
    private String assignedBy;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    @Column(name = "first_activated_at")
    private Instant firstActivatedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
