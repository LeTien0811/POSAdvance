package com.posadvance.platform.merchant.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

/**
 * Liên kết chỉ được tạo sau khi Merchant Owner chấp thuận.
 * Quy trình rời hoặc chuyển Group chưa được định nghĩa.
 */
@Entity
@Table(name = "merchant_group_assignments", schema = "merchants_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MerchantGroupAssignment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "assignment_id", nullable = false, updatable = false)
    private String assignmentId;

    @Column(name = "group_id", nullable = false, updatable = false)
    private String groupId;

    @Column(name = "merchant_id", nullable = false, updatable = false)
    private String merchantId;

    @Column(name = "status", length = 16)
    private String status;

    @Column(name = "approved_by_membership_id", nullable = false, updatable = false)
    private String approvedByMembershipId;

    @CreationTimestamp
    @Column(name = "approved_at", nullable = false, updatable = false)
    private Instant approvedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
