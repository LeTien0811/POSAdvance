package com.posadvance.platform.membership.internal.service.invitation;

import com.posadvance.platform.membership.api.invitation.InvitationDeliveryApi;
import com.posadvance.platform.membership.internal.repository.invitation.StaffInvitationRepository;
import com.posadvance.platform.membership.internal.repository.invitation.StoreInvitationRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.notification.api.MailContracts.TemplateKey;
import com.posadvance.platform.notification.api.NotificationApi;
import com.posadvance.platform.notification.api.NotificationApi.RecipientKind;
import com.posadvance.platform.notification.api.NotificationApi.RecipientReference;
import com.posadvance.platform.notification.api.NotificationApi.SendMailCommand;
import com.posadvance.platform.notification.api.NotificationApi.SourceKind;
import com.posadvance.platform.notification.api.NotificationApi.SourceReference;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class InvitationDeliveryService implements InvitationDeliveryApi {
    private final StaffInvitationRepository staff;
    private final StoreInvitationRepository stores;
    private final MerchantStoreAssignmentApi bindings;
    private final NotificationApi notifications;
    private final org.springframework.beans.factory.ObjectProvider<GroupInvitationService> groupInvitations;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueApprovedInvitation(String type, String id) {
        if ("GROUP_INVITATION".equals(type)) {
            groupInvitations.getObject().enqueueApproved(id);
            return;
        }
        if ("MERCHANT_INVITATION".equals(type)) {
            var invitation = staff.findById(id).orElseThrow();
            enqueue(SourceKind.MERCHANT_INVITATION, id, invitation.getGeneration(), TemplateKey.MERCHANT_INVITATION,
                    invitation.getMerchantId(), null);
            return;
        }
        if ("STORE_INVITATION".equals(type)) {
            var invitation = stores.findById(id).orElseThrow();
            var binding = bindings.findActiveAssignmentByStoreId(invitation.getStoreId()).orElseThrow();
            enqueue(SourceKind.STORE_INVITATION, id, invitation.getGeneration(), TemplateKey.STORE_INVITATION,
                    binding.merchantId(), invitation.getStoreId());
            return;
        }
        throw new IllegalArgumentException("UNSUPPORTED_INVITATION_COMMAND");
    }

    private void enqueue(SourceKind kind, String id, String generation, TemplateKey template,
            String merchantId, String storeId) {
        notifications.enqueue(new SendMailCommand(new SourceReference(kind, id, generation),
                new RecipientReference(RecipientKind.INVITEE, id), template, merchantId, storeId));
    }
}
