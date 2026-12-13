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
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import lombok.Builder;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** Kỳ làm việc đích. Chưa được dùng để cấp quyền trước khi hoàn tất cutover. */
@Entity
@Table(schema = "membership_schema", name = "member_working_context", indexes = {
        @Index(name = "idx_working_member_status", columnList = "member_id,working_status"),
        @Index(name = "idx_working_role_status", columnList = "role_id,working_status"),
        @Index(name = "idx_working_place_status", columnList = "working_scope,working_space_id,working_status")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class MemberWorkingContext {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "working_id", nullable = false, updatable = false)
    private String workingId;

    @Column(name = "member_id", nullable = false, updatable = false)
    private String memberId;

    @Column(name = "working_space_id", nullable = false, updatable = false)
    private String workingSpaceId;

    @Column(name = "working_scope", nullable = false, updatable = false, length = 16)
    private String workingScope;

    @Column(name = "legacy_merchant_assignment_id", updatable = false)
    private String legacyMerchantAssignmentId;

    @Column(name = "invitation_domain", updatable = false, length = 16)
    private String invitationDomain;

    @Column(name = "member_type", nullable = false, updatable = false, length = 16)
    private String memberType;

    @Column(name = "role_id", nullable = false)
    private String roleId;

    @Column(name = "working_start", nullable = false)
    private LocalDate workingStart;

    @Column(name = "working_end")
    private LocalDate workingEnd;

    @Column(name = "time_zone_id", nullable = false, length = 64)
    private String timeZoneId;

    @Column(name = "working_status", nullable = false, length = 16)
    private String workingStatus;

    @Column(name = "created_by", nullable = false, updatable = false)
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    public void changeRole(String newRoleId, String actorId) {
        this.roleId = newRoleId;
        this.updatedBy = actorId;
    }

    public void changeStatus(String newStatus, String actorId) {
        this.workingStatus = newStatus;
        this.updatedBy = actorId;
    }

    public void changeDates(LocalDate start, LocalDate end, String zone, String actorId) {
        this.workingStart = start;
        this.workingEnd = end;
        this.timeZoneId = zone;
        this.updatedBy = actorId;
    }
}
