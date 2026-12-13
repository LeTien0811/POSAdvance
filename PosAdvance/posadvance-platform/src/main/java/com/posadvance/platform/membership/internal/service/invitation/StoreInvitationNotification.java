package com.posadvance.platform.membership.internal.service.invitation;

import com.posadvance.platform.membership.internal.repository.invitation.StoreInvitationRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.notification.api.MailContracts.TemplateKey;
import com.posadvance.platform.notification.api.NotificationApi.*;
import com.posadvance.platform.notification.api.NotificationSource;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.workflow.api.ApprovalApi;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class StoreInvitationNotification implements NotificationSource {
    private final StoreInvitationRepository invitations;
    private final MerchantStoreAssignmentApi bindings;
    private final StoreQueryApi stores;
    private final InvitationNotificationLink links;
    private final ApprovalApi approvals;

    @Override
    public SourceKind kind() { return SourceKind.STORE_INVITATION; }

    @Override
    public Content resolve(SendMailCommand command) {
        var invitation = invitations.findById(command.source().id()).orElseThrow();
        var binding = bindings.findActiveAssignmentByStoreId(invitation.getStoreId()).orElseThrow();
        if (command.template() != TemplateKey.STORE_INVITATION || command.recipient().kind() != RecipientKind.INVITEE
                || !invitation.getInvitationId().equals(command.recipient().id())
                || !invitation.getGeneration().equals(command.source().revision())
                || !binding.merchantId().equals(command.merchantId())
                || !invitation.getStoreId().equals(command.storeId())
                || !Objects.equals(binding.assignmentId(), invitation.getBindingId())
                || !Objects.equals(binding.version(), invitation.getBindingVersion())
                || stores.findStatus(invitation.getStoreId()) != StoreStatus.ACTIVE
                || !"PENDING".equals(invitation.getStatus()) || invitation.getExpiresAt() == null
                || !invitation.getExpiresAt().isAfter(Instant.now())) {
            throw new IllegalStateException("STORE_INVITATION_NOTIFICATION_STALE");
        }
        approvals.verifyInvitationApproval(invitation.getApprovalRequestId(), binding.merchantId(),
                invitation.getInvitedBy(), invitation.getInvitationId(), invitation.getProposalHash());
        String link = links.create("store-invitation", invitation.getInvitationId(), invitation.getGeneration(),
                invitation.getTokenHash());
        return new Content(invitation.getEmail(), Map.of("firstName", invitation.getFirstName()), link);
    }
}
