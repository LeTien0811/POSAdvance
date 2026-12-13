package com.posadvance.platform.workflow.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.notification.api.MailContracts.TemplateKey;
import com.posadvance.platform.notification.api.NotificationApi.RecipientKind;
import com.posadvance.platform.notification.api.NotificationApi.SendMailCommand;
import com.posadvance.platform.notification.api.NotificationApi.SourceKind;
import com.posadvance.platform.notification.api.NotificationSource;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequest;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequestRepository;
import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class WorkflowNotificationSource implements NotificationSource {
    private final ApprovalRequestRepository requests;
    private final MemberContextApi members;
    private final ObjectProvider<WorkflowSubmission> submissions;
    private final ObjectMapper mapper;

    @Override
    public SourceKind kind() {
        return SourceKind.APPROVAL;
    }

    private CurrentActorContext requester(ApprovalRequest request, SendMailCommand command) {
        try {
            CurrentActorContext actor = mapper.readValue(request.getRequesterContext(), CurrentActorContext.class);
            if (!command.recipient().id().equals(actor.membershipDomain() + ":" + actor.membershipId())
                    || !Objects.equals(request.getRequesterMembershipId(), actor.membershipId())
                    || !Objects.equals(request.getRequesterUserId(), actor.subject())
                    || request.getRequesterDomain() != actor.membershipDomain()
                    || !WorkflowSubmission.matches(request, actor)
                    || !Objects.equals(request.getStoreId(), actor.storeId())) throw denied();
            return members.resolveWorkflowMember(actor);
        } catch (IOException ex) {
            throw denied();
        }
    }

    private CurrentActorContext approver(ApprovalRequest request, SendMailCommand command) {
        for (CurrentActorContext actor : (request.getGroupId() == null ? members.findWorkflowMembers(request.getMerchantId(), request.getStoreId()) : members.findGroupWorkflowMembers(request.getGroupId()))) {
            String recipientId = actor.membershipDomain() + ":" + actor.membershipId();
            if (command.recipient().id().equals(recipientId)
                    && submissions.getObject().canReview(request, actor)) {
                return actor;
            }
        }
        throw denied();
    }

    @Override
    public Content resolve(SendMailCommand command) {
        ApprovalRequest request = requests.findById(command.source().id()).orElseThrow();
        if (submissions.getObject().withdrawn(request)) throw denied();
        if (!Objects.equals(request.getGroupId(), command.groupId()) || !Objects.equals(request.getMerchantId(), command.merchantId())
                || !Objects.equals(request.getStoreId(), command.storeId())) throw denied();
        CurrentActorContext actor;
        if (command.recipient().kind() == RecipientKind.REQUESTER) {
            actor = requester(request, command);
        } else if (command.recipient().kind() == RecipientKind.APPROVER
                && command.template() == TemplateKey.APPROVAL_REQUEST) {
            actor = approver(request, command);
        } else {
            throw denied();
        }
        if (command.template() == TemplateKey.APPROVAL_REQUEST) {
            if (command.recipient().kind() != RecipientKind.APPROVER
                    || !Set.of("PENDING_START", "PENDING_CONFIGURATION", "PENDING_APPROVAL").contains(request.getStatus())
                    || !"SUBMITTED".equals(command.source().revision())) throw denied();
        } else if (command.template() == TemplateKey.APPROVAL_REJECTED) {
            if (!"REJECTED".equals(request.getStatus()) || !"REJECTED".equals(command.source().revision())) throw denied();
        } else if (Set.of(TemplateKey.APPROVAL_RESULT, TemplateKey.ROLE_CHANGE_APPLIED,
                TemplateKey.MEMBERSHIP_ASSIGNMENT_APPLIED).contains(command.template())) {
            if (!"APPLIED".equals(request.getStatus()) || !"APPLIED".equals(command.source().revision())) throw denied();
        } else {
            throw denied();
        }
        String email = members.findWorkflowContactEmail(actor).orElseThrow(WorkflowNotificationSource::denied);
        return new Content(email, Map.of("sourceReference", request.getRequestId(),
                "message", "Yêu cầu " + request.getCommandType() + ": " + request.getStatus()), null);
    }

    private static RuntimeException denied() {
        return new IllegalStateException("WORKFLOW_NOTIFICATION_SCOPE_OR_STATE_DENIED");
    }
}
