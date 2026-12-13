package com.posadvance.platform.merchant.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "staffing_request", schema = "merchants_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class StaffingRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "staffing_request_id", nullable = false)
    @EqualsAndHashCode.Include
    private String staffingRequestId;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id")
    private String storeId;

    @Column(name = "requested_by_membership_id", nullable = false)
    private String requestedByMembershipId;

    @Column(name = "request_type", nullable = false)
    private String requestType;

    @Column(name = "reason")
    private String reason;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "reviewed_by_membership_id")
    private String reviewedByMembershipId;

    @Column(name = "review_note")
    private String reviewNote;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "workflow_instance_key")
    private String workflowInstanceKey;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
