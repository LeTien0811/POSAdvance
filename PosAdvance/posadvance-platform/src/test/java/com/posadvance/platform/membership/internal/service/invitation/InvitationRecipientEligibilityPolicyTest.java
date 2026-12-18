package com.posadvance.platform.membership.internal.service.invitation;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.entity.Membership;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class InvitationRecipientEligibilityPolicyTest {
    private final MemberContextRepository members = mock(MemberContextRepository.class);
    private final MemberWorkingContextRepository working = mock(MemberWorkingContextRepository.class);
    private final InvitationRecipientEligibilityPolicy policy =
            new InvitationRecipientEligibilityPolicy(members, working);

    @Test void unknownRecipientAllowed() {
        when(members.findByEmailIgnoreCase("new@example.com")).thenReturn(Optional.empty());
        assertDoesNotThrow(() -> policy.requireEligibleByEmail(" New@Example.com ", "issuer"));
    }

    @Test void workingRecipientRejected() {
        Membership member = mock(Membership.class);
        when(member.membershipId()).thenReturn("m1");
        when(member.subject()).thenReturn("other");
        when(members.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(member));
        when(working.findByMemberIdAndWorkingStatusIn("m1", List.of("PENDING", "WORKING")))
                .thenReturn(List.of(mock(com.posadvance.platform.membership.internal.entity.MemberWorkingContext.class)));
        var ex = assertThrows(BusinessException.class,
                () -> policy.requireEligibleByEmail("owner@example.com", "issuer"));
        assertEquals("MEMBER_ALREADY_WORKING", ex.getMessage());
    }

    private Membership member(String status, String reason) {
        Membership m = mock(Membership.class);
        when(m.membershipId()).thenReturn("m1"); when(m.subject()).thenReturn("other");
        when(m.status()).thenReturn(status); when(m.statusReason()).thenReturn(reason);
        when(members.findByEmailIgnoreCase("a@example.com")).thenReturn(Optional.of(m));
        when(working.findByMemberIdAndWorkingStatusIn(eq("m1"), anyList())).thenReturn(List.of());
        return m;
    }
    @Test void pendingRejected() {
        member("ACTIVE", null);
        when(working.findByMemberIdAndWorkingStatusIn(eq("m1"), anyList()))
            .thenReturn(List.of(mock(com.posadvance.platform.membership.internal.entity.MemberWorkingContext.class)));
        assertEquals("MEMBER_ALREADY_WORKING", assertThrows(BusinessException.class,
            () -> policy.requireEligibleByEmail("a@example.com", "issuer")).getMessage());
    }
    @Test void workEndedAllowed() { member("INACTIVE", "WORK_ENDED");
        assertDoesNotThrow(() -> policy.requireEligibleByEmail("a@example.com", "issuer")); }
    @Test void restrictedRejected() { member("INACTIVE", "SUSPENDED");
        assertEquals("MEMBER_RESTRICTED", assertThrows(BusinessException.class,
            () -> policy.requireEligibleByEmail("a@example.com", "issuer")).getMessage()); }
    @Test void adminLockedRejectedEvenWithWorkEndedReason() {
        Membership m = member("INACTIVE", "WORK_ENDED");
        when(m.statusOrigin()).thenReturn("ADMIN_LOCK");
        assertEquals("ACCOUNT_LOCKED", assertThrows(BusinessException.class,
            () -> policy.requireEligibleByEmail("a@example.com", "issuer")).getMessage());
    }
    @Test void suspendedRejectedWithUntil() {
        Membership m = member("SUSPENDED", null);
        when(m.suspendedUntil()).thenReturn(java.time.Instant.parse("2026-12-25T00:00:00Z"));
        var ex = assertThrows(BusinessException.class,
            () -> policy.requireEligibleByEmail("a@example.com", "issuer"));
        assertEquals("ACCOUNT_SUSPENDED", ex.getMessage());
        assertEquals("2026-12-25T00:00:00Z", ex.getDetails().get("suspendedUntil"));
    }
    @Test void selfRejected() { member("ACTIVE", null);
        assertEquals("INVITATION_SELF_NOT_ALLOWED", assertThrows(BusinessException.class,
            () -> policy.requireEligibleByEmail("a@example.com", "other")).getMessage()); }
}
