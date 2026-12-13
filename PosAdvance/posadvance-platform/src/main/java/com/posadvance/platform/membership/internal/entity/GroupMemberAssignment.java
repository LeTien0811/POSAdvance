package com.posadvance.platform.membership.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "group_member_assignment", schema = "membership_schema", indexes = {
        @Index(name = "idx_group_member_status", columnList = "member_id, working_status"),
        @Index(name = "idx_group_assignment_status", columnList = "group_id, working_status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GroupMemberAssignment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "group_member_assignment_id", nullable = false, updatable = false)
    private String assignmentId;

    @Column(name = "group_id", nullable = false, updatable = false)
    private String groupId;

    @Column(name = "member_id", nullable = false, updatable = false)
    private String memberId;

    @Column(name = "membership_type", nullable = false, length = 30)
    private String membershipType;

    @Column(name = "working_scope", nullable = false, length = 30)
    private String workingScope;

    @Column(name = "working_status", nullable = false, length = 30)
    private String workingStatus;

    @Column(name = "first_activated_at")
    private Instant firstActivatedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "assigned_by", updatable = false)
    private String assignedBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
