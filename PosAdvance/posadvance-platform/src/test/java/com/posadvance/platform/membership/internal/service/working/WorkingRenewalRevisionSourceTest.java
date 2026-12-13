package com.posadvance.platform.membership.internal.service.working;

import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.entity.MemberWorkingRenewal;
import com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorkingRenewalRevisionSourceTest {
    @Test
    void returnedDraftCannotReuseThePriorSignature() {
        var work = MemberWorkingContext.builder().workingId("synthetic-work").memberId("synthetic-member")
                .workingSpaceId("synthetic-group").workingScope("GROUP").timeZoneId("Asia/Ho_Chi_Minh").build();
        var start = LocalDate.of(2026, 12, 12);
        var old = new MemberWorkingRenewal(work, "synthetic-manager");
        old.revise(start, start.plusDays(30), "synthetic-role", "signed content");
        var now = Instant.parse("2026-12-11T00:00:00Z");
        old.submit("old-content-hash", now);
        old.sign(now);
        old.decide(WorkingRenewalStatus.REJECTED, "synthetic-reviewer", "correct the term", now);

        var revised = new MemberWorkingRenewal(work, old.getCreatedBy());
        revised.revise(old.getWorkingStart(), old.getWorkingEnd(), old.getRoleId(), "corrected content");
        revised.referencePrevious("synthetic-renewal");

        assertEquals("old-content-hash", old.getContentHash());
        assertEquals(now, old.getSignedAt());
        assertEquals(WorkingRenewalStatus.DRAFT, revised.getStatus());
        assertEquals("synthetic-renewal", revised.getPreviousRenewalId());
        assertNull(revised.getSignedAt());
        assertNull(revised.getContentHash());
    }
    @Test
    void cancellationAfterApprovalPreservesSignatureAndReview() {
        var work = MemberWorkingContext.builder().workingId("work").memberId("member")
                .workingSpaceId("group").workingScope("GROUP").timeZoneId("UTC").build();
        var row = new MemberWorkingRenewal(work, "manager");
        var date = LocalDate.of(2026, 12, 12);
        var time = Instant.parse("2026-12-11T00:00:00Z");
        row.revise(date, date.plusDays(30), "role", "term");
        row.submit("signed-hash", time);
        row.sign(time);
        row.decide(WorkingRenewalStatus.APPROVED, "reviewer", "approved reason", time);
        row.cancel("manager", "cancelled reason", time.plusSeconds(60));
        assertEquals(WorkingRenewalStatus.CANCELLED, row.getStatus());
        assertEquals("signed-hash", row.getContentHash());
        assertEquals("reviewer", row.getDecidedBy());
        assertEquals("approved reason", row.getDecisionReason());
        assertEquals("cancelled reason", row.getCancellationReason());
        assertThrows(IllegalStateException.class, () -> row.apply("new-work", time.plusSeconds(120)));
    }

    @Test
    void appliedRenewalCannotBeCancelled() {
        var work = MemberWorkingContext.builder().workingId("work").memberId("member")
                .workingSpaceId("group").workingScope("GROUP").timeZoneId("UTC").build();
        var row = new MemberWorkingRenewal(work, "manager");
        var date = LocalDate.of(2026, 12, 12);
        var time = Instant.parse("2026-12-11T00:00:00Z");
        row.revise(date, date.plusDays(30), "role", "term");
        row.submit("signed-hash", time);
        row.sign(time);
        row.decide(WorkingRenewalStatus.APPROVED, "reviewer", "approved", time);
        row.apply("new-work", time.plusSeconds(60));

        // DEC-01: APPLIED là trạng thái cuối, cancel phải bị từ chối.
        assertThrows(IllegalStateException.class,
                () -> row.cancel("manager", "too late", time.plusSeconds(120)));
        assertEquals(WorkingRenewalStatus.APPLIED, row.getStatus());
    }
}
