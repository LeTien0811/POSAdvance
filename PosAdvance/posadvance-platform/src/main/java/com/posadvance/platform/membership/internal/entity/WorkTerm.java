package com.posadvance.platform.membership.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

/** Mỗi lần lập hoặc gia hạn lưu một kỳ hạn mới, không ghi đè kỳ hạn trước. */
@Entity
@Table(name = "work_terms", schema = "membership_schema",
        uniqueConstraints = @UniqueConstraint(name = "uk_work_term_revision",
                columnNames = {"assignment_domain", "assignment_id", "revision"}),
        indexes = @Index(name = "idx_work_term_assignment", columnList = "assignment_domain, assignment_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkTerm {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "term_id", nullable = false, updatable = false)
    private String termId;

    @Column(name = "assignment_id", nullable = false, updatable = false)
    private String assignmentId;

    @Column(name = "assignment_domain", nullable = false, updatable = false, length = 16)
    private String assignmentDomain;

    @Column(name = "revision", nullable = false, updatable = false)
    private long revision;

    @Column(name = "start_date", nullable = false, updatable = false)
    private LocalDate startDate;

    @Column(name = "end_date", updatable = false)
    private LocalDate endDate;

    @Column(name = "time_zone_id", nullable = false, updatable = false, length = 64)
    private String timeZoneId;

    @Column(name = "created_by", nullable = false, updatable = false)
    private String createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
