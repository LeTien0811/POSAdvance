package com.posadvance.platform.membership.internal.entity;

import com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(schema = "membership_schema", name = "member_working_renewal")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberWorkingRenewal {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String renewalId;

    private String memberId;
    private String workingId;
    private String workingSpaceId;
    private String workingScope;
    private String timeZoneId;
    private String roleId;
    private LocalDate workingStart;
    private LocalDate workingEnd;
    private String description;
    private String createdBy;
    private String decidedBy;
    private String decisionReason;
    private String contentHash;
    private Long contentRevision;
    private Long signedRevision;
    private Instant submittedAt;
    private Instant signedAt;
    private Instant decidedAt;
    private Instant appliedAt;
    private String cancelledBy;
    private String cancellationReason;
    private Instant cancelledAt;
    private String newWorkingId;
    private String previousRenewalId;

    @Enumerated(EnumType.STRING)
    private WorkingRenewalStatus status;

    @CreationTimestamp
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    @Version
    private Long version;

    public MemberWorkingRenewal(MemberWorkingContext work, String creator) {
        memberId = work.getMemberId();
        workingId = work.getWorkingId();
        workingSpaceId = work.getWorkingSpaceId();
        workingScope = work.getWorkingScope();
        timeZoneId = work.getTimeZoneId();
        createdBy = creator;
        status = WorkingRenewalStatus.DRAFT;
        contentRevision = 0L;
    }

    public void revise(LocalDate start, LocalDate end, String role, String description) {
        workingStart = start;
        workingEnd = end;
        roleId = role;
        this.description = description;
        contentRevision++;
        // Sửa nội dung sau khi member đã ký: chữ ký revision cũ hết hiệu
        // lực, đơn quay về DRAFT và member phải ký lại revision mới.
        contentHash = null;
        submittedAt = null;
        signedAt = null;
        signedRevision = null;
        decidedBy = null;
        decisionReason = null;
        decidedAt = null;
        status = WorkingRenewalStatus.DRAFT;
    }

    public void submit(String hash, Instant now) {
        decidedBy = null;
        decisionReason = null;
        decidedAt = null;
        contentHash = hash;
        submittedAt = now;
        status = WorkingRenewalStatus.PENDING_SIGNATURE;
    }

    public void returnUnsignedToDraft(String actor, String reason, Instant now) {
        contentRevision++;
        contentHash = null;
        submittedAt = null;
        signedAt = null;
        signedRevision = null;
        decide(WorkingRenewalStatus.DRAFT, actor, reason, now);
    }

    public void sign(Instant now) {
        signedRevision = contentRevision;
        signedAt = now;
        status = WorkingRenewalStatus.PENDING_APPROVAL;
    }

    public void decide(WorkingRenewalStatus status, String actorId, String reason, Instant now) {
        this.status = status;
        decidedBy = actorId;
        decisionReason = reason;
        decidedAt = now;
    }

    public void cancel(String actorId, String reason, Instant now) {
        if (status == WorkingRenewalStatus.APPLIED || status == WorkingRenewalStatus.CANCELLED
                || status == WorkingRenewalStatus.REJECTED) throw new IllegalStateException("RENEWAL_CANNOT_BE_CANCELLED");
        status = WorkingRenewalStatus.CANCELLED;
        cancelledBy = actorId;
        cancellationReason = reason;
        cancelledAt = now;
    }

    public void referencePrevious(String id) {
        previousRenewalId = id;
    }

    public void apply(String workingId, Instant now) {
        if (status != WorkingRenewalStatus.APPROVED) throw new IllegalStateException("RENEWAL_MUST_BE_APPROVED");
        newWorkingId = workingId;
        appliedAt = now;
        status = WorkingRenewalStatus.APPLIED;
    }
}
