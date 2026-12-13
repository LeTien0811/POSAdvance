package com.posadvance.platform.membership.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;


import java.time.LocalDateTime;

@Entity
@Table(name = "membership_roles_assignment", schema = "membership_schema", indexes = {
                @Index(name = "idx_membership_roles_role_id", columnList = "role_id"),
                @Index(name = "idx_membership_roles_member_id", columnList = "membership_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MembershipRolesAssignment {

        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        @Column(name = "membership_role_id", nullable = false)
        private String membershipRoleId;

        @Column(name = "membership_id", nullable = false)
        private String memberId;

        @Column(name = "role_id", nullable = false)
        private String roleId;

        // Bản ghi cũ chưa gắn phân công không được dùng để xác định quyền.
        @Column(name = "work_assignment_id")
        private String workAssignmentId;

        @Column(name = "work_assignment_domain")
        private String workAssignmentDomain;

        // Số thứ tự do backend tăng theo phân công, không phải version của từng dòng JPA.
        @Column(name = "assignment_revision")
        private Long assignmentRevision;

        @Column(name = "assigned_by", nullable = false)
        private String assignedBy;

        @Column(name = "status", nullable = false)
        @Builder.Default
        private String status = "ACTIVE";

        @Column(name = "revoked_at")
        private LocalDateTime revokedAt;

        @Column(name = "revoked_by")
        private String revokedBy;

        @CreationTimestamp
        @Column(name = "assigned_at", nullable = false)
        private LocalDateTime assignedAt;
}
