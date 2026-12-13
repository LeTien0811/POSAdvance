package com.posadvance.platform.workflow.internal;

import com.posadvance.platform.workflow.internal.persistence.ApprovalEvent;
import com.posadvance.platform.workflow.internal.persistence.ApprovalEventRepository;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequest;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import com.posadvance.platform.common.context.CurrentActorContext;
import java.time.Instant;
import java.util.UUID;
/** Preserve the blocked request even when the enclosing source invocation returns 202 and rolls back. */
@Service @RequiredArgsConstructor
class BlockedApprovalStore {
    private final ApprovalRequestRepository requests;private final ApprovalEventRepository events;
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void persist(ApprovalRequest row,CurrentActorContext actor,String decisionId) {
        requests.saveAndFlush(row);var e=new ApprovalEvent();e.setEventId(UUID.randomUUID().toString());e.setRequestId(row.getRequestId());e.setEventType("REQUEST_BLOCKED");e.setActorUserId(actor.subject());e.setActorMembershipId(actor.membershipId());e.setOccurredAt(Instant.now());e.setEvidence("CAMUNDA_ROUTING_CONTRACT_REQUIRED;requestDecision="+decisionId);events.save(e);
    }
}
