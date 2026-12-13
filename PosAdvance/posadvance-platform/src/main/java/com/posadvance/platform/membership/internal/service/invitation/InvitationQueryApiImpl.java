package com.posadvance.platform.membership.internal.service.invitation;

import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.membership.api.dto.InvitationFacts;
import com.posadvance.platform.membership.api.invitation.InvitationQueryApi;
import com.posadvance.platform.membership.internal.repository.invitation.InvitationQueryRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class InvitationQueryApiImpl implements InvitationQueryApi {
    private final InvitationQueryRepository invitations;

    @Override
    public Optional<InvitationFacts> findInvitation(MembershipDomain domain, String targetId, String invitationId) {
        if (domain == null || targetId == null || targetId.isBlank()
                || invitationId == null || invitationId.isBlank()) {
            return Optional.empty();
        }
        return invitations.findInvitation(domain, targetId, invitationId);
    }
}
