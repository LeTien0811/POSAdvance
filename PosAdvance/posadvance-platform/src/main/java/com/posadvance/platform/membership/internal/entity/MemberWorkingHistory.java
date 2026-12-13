package com.posadvance.platform.membership.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import lombok.Builder;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Snapshot lịch sử; việc ghi phải cùng transaction với thay đổi công việc. */
@Entity
@Table(schema = "membership_schema", name = "member_working_history", indexes = {
        @Index(name = "idx_work_history_member", columnList = "member_id,changed_at"),
        @Index(name = "idx_work_history_place", columnList = "working_scope,working_space_id,changed_at"),
        @Index(name = "idx_work_history_group", columnList = "group_id,changed_at"),
        @Index(name = "idx_work_history_merchant", columnList = "merchant_id,changed_at"),
        @Index(name = "idx_work_history_store", columnList = "store_id,changed_at")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class MemberWorkingHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "history_id", nullable = false, updatable = false)
    private String historyId;

    @Column(name = "working_id", nullable = false, updatable = false)
    private String workingId;

    @Column(name = "member_id", nullable = false, updatable = false)
    private String memberId;

    @Column(name = "working_space_id", nullable = false, updatable = false)
    private String workingSpaceId;

    @Column(name = "working_scope", nullable = false, updatable = false, length = 16)
    private String workingScope;

    @Column(name = "group_id", updatable = false)
    private String groupId;

    @Column(name = "merchant_id", updatable = false)
    private String merchantId;

    @Column(name = "store_id", updatable = false)
    private String storeId;

    @Column(name = "action", nullable = false, updatable = false, length = 64)
    private String action;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_snapshot", columnDefinition = "jsonb", updatable = false)
    private String beforeSnapshot;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_snapshot", nullable = false, columnDefinition = "jsonb", updatable = false)
    private String afterSnapshot;

    @Column(name = "changed_by", nullable = false, updatable = false)
    private String changedBy;

    @CreationTimestamp
    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    @Column(name = "reason", columnDefinition = "text", updatable = false)
    private String reason;
}
