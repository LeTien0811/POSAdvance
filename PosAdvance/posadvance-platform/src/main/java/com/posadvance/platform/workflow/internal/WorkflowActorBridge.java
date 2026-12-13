package com.posadvance.platform.workflow.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.workflow.api.ApprovedExecutionActorApi;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
@RequiredArgsConstructor
class WorkflowActorBridge implements ApprovedExecutionActorApi {
    private final ObjectMapper mapper;

    @Override
    public Optional<CurrentActorContext> currentApprovedActor() {
        var request = ApprovalExecutionScope.CURRENT.get();
        if (request == null || request.getRequesterContext() == null
                || !TransactionSynchronizationManager.isActualTransactionActive()) return Optional.empty();
        try {
            CurrentActorContext actor = mapper.readValue(request.getRequesterContext(), CurrentActorContext.class);
            if (actor == null || !Objects.equals(actor.membershipId(), request.getRequesterMembershipId())
                    || !Objects.equals(actor.subject(), request.getRequesterUserId())
                    || !WorkflowSubmission.matches(request, actor)
                    || actor.membershipDomain() != request.getRequesterDomain()) {
                throw new IllegalStateException("INVALID_APPROVED_ACTOR");
            }
            return Optional.of(actor);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("INVALID_APPROVED_ACTOR", ex);
        }
    }
}
