package com.posadvance.platform.membership.internal.service.invitation;

import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.context.InvitationIdentityProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.membership.api.invitation.InvitationTokens;
import com.posadvance.platform.membership.api.invitation.InvitationWriteApi;
import com.posadvance.platform.membership.api.membership.MemberWriteApi;
import com.posadvance.platform.membership.internal.repository.invitation.InvitationRecipientRepository;
import com.posadvance.platform.membership.internal.repository.invitation.StaffInvitationRepository;
import com.posadvance.platform.membership.internal.repository.invitation.StoreInvitationRepository;
import java.time.Instant;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.http.HttpStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class InvitationWriteApiImpl implements InvitationWriteApi {
    private final InvitationRecipientRepository recipients;
    private final MemberWriteApi members;
    private final StaffInvitationRepository staffInvitations;
    private final StoreInvitationRepository storeInvitations;
    private final InvitationIdentityProvider identities;
    private final NativeIdentityFenceApi identityFence;
    private final InvitationTokens tokens;
    private final EntityManager entityManager;
    private final InvitationLifecycleService lifecycle;

    @Override
    public void accept(MembershipDomain domain, String invitationId, String token) {
        if (domain == MembershipDomain.MERCHANT) lifecycle.acceptStaff(invitationId, token);
        else if (domain == MembershipDomain.STORE) lifecycle.acceptStore(invitationId, token);
        else throw invalidInvitation();
    }

    @Override
    public void decline(MembershipDomain domain, String invitationId, String token) {
        if (domain == MembershipDomain.MERCHANT) lifecycle.declineStaff(invitationId, token);
        else if (domain == MembershipDomain.STORE) lifecycle.declineStore(invitationId, token);
        else throw invalidInvitation();
    }

    @Override
    public void revoke(MembershipDomain domain, String storeId, String invitationId, Long version) {
        if (domain == MembershipDomain.MERCHANT) lifecycle.manageStaff(invitationId, version, false);
        else if (domain == MembershipDomain.STORE) lifecycle.manageStore(storeId, invitationId, version, false);
        else throw invalidInvitation();
    }

    @Override
    public void reissue(MembershipDomain domain, String storeId, String invitationId, Long version) {
        if (domain == MembershipDomain.MERCHANT) lifecycle.manageStaff(invitationId, version, true);
        else if (domain == MembershipDomain.STORE) lifecycle.manageStore(storeId, invitationId, version, true);
        else throw invalidInvitation();
    }

    private BusinessException invalidInvitation() {
        return new BusinessException("INVITATION_INVALID", HttpStatus.FORBIDDEN);
    }

    private void verifyRecipient(MembershipDomain domain, String invitationId, String targetId, String subject,
            String token) {
        var identity = identities.currentVerified();
        if (domain == null || invitationId == null || targetId == null || subject == null
                || !subject.equals(identity.userId())) throw invalidInvitation();
        if (domain == MembershipDomain.MERCHANT) {
            var invitation = staffInvitations.lockById(invitationId).orElseThrow(this::invalidInvitation);
            entityManager.refresh(invitation, LockModeType.PESSIMISTIC_WRITE);
            if (!targetId.equals(invitation.getMerchantId()) || invitation.getStatus() == null
                    || !"PENDING".equals(invitation.getStatus().name())
                    || invitation.getExpiresAt() == null || !invitation.getExpiresAt().isAfter(Instant.now())
                    || invitation.getEmail() == null || !identity.email().equalsIgnoreCase(invitation.getEmail().trim())
                    || !tokens.matches(token, invitation.getTokenHash())) throw invalidInvitation();
            return;
        }
        if (domain == MembershipDomain.STORE) {
            var invitation = storeInvitations.lockById(invitationId).orElseThrow(this::invalidInvitation);
            entityManager.refresh(invitation, LockModeType.PESSIMISTIC_WRITE);
            if (!targetId.equals(invitation.getStoreId()) || !"PENDING".equals(invitation.getStatus())
                    || invitation.getExpiresAt() == null || !invitation.getExpiresAt().isAfter(Instant.now())
                    || invitation.getEmail() == null || !identity.email().equalsIgnoreCase(invitation.getEmail().trim())
                    || !tokens.matches(token, invitation.getTokenHash())) throw invalidInvitation();
            return;
        }
        throw invalidInvitation();
    }

    @Override
    public String resolveInvitationRecipient(MembershipDomain domain, String invitationId, String targetId, String subject) {
        String membershipId = members.resolveVerifiedIdentity(subject);
        recipients.assertRecipient(domain, invitationId, targetId, membershipId);
        return membershipId;
    }

    @Override
    public String reserveVerifiedInvitation(MembershipDomain domain, String invitationId, String targetId, String subject,
            String token) {
        if (subject == null || subject.isBlank()) throw invalidInvitation();
        return identityFence.withinUsers(java.util.List.of(subject), () -> {
            verifyRecipient(domain, invitationId, targetId, subject, token);
            String membershipId = members.resolveVerifiedIdentity(subject);
            recipients.reserve(domain, invitationId, targetId, membershipId);
            return membershipId;
        });
    }

    @Override
    public void clearInvitationRecipient(MembershipDomain domain, String invitationId) {
        recipients.clear(domain, invitationId);
    }
}
