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
}
