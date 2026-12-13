package com.posadvance.platform.membership.internal.service.invitation;

import com.posadvance.platform.membership.internal.enums.InvitationStatus;
import com.posadvance.platform.membership.internal.repository.invitation.StaffInvitationRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.notification.api.MailContracts.TemplateKey;
import com.posadvance.platform.notification.api.NotificationApi.*;
import com.posadvance.platform.notification.api.NotificationSource;
import com.posadvance.platform.workflow.api.ApprovalApi;
import java.time.Instant;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class MerchantInvitationNotification implements NotificationSource {
    private final StaffInvitationRepository invitations;
    private final MerchantQueryApi merchants;
    private final InvitationNotificationLink links;
    private final ApprovalApi approvals;

    @Override
    public SourceKind kind() { return SourceKind.MERCHANT_INVITATION; }

    @Override
    public Content resolve(SendMailCommand command) {
        var invitation = invitations.findById(command.source().id()).orElseThrow();
        if (command.template() != TemplateKey.MERCHANT_INVITATION
                || command.recipient().kind() != RecipientKind.INVITEE
                || !invitation.getInvitationId().equals(command.recipient().id())
                || !invitation.getGeneration().equals(command.source().revision())
                || !invitation.getMerchantId().equals(command.merchantId()) || command.storeId() != null
                || !"GENERIC".equals(invitation.getDeliveryChannel()) || invitation.getStatus() != InvitationStatus.PENDING
                || invitation.getExpiresAt() == null || !invitation.getExpiresAt().isAfter(Instant.now())) {
            throw new IllegalStateException("MERCHANT_INVITATION_NOTIFICATION_STALE");
        }
        approvals.verifyInvitationApproval(invitation.getApprovalRequestId(), invitation.getMerchantId(),
                invitation.getInvitedBy(), invitation.getInvitationId(), invitation.getApprovedProposalHash());
        var merchant = merchants.findById(invitation.getMerchantId()).filter(m -> m.isActive()).orElseThrow();
        String link = links.create("staff-invitation", invitation.getInvitationId(), invitation.getGeneration(),
                invitation.getTokenHash());
        return new Content(invitation.getEmail(), Map.of("firstName", invitation.getFirstName(),
                "merchantName", merchant.displayName()), link);
    }
}
