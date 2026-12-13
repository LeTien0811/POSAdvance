package com.posadvance.platform.workflow.internal;

import com.posadvance.platform.workflow.internal.persistence.ApprovalRequest;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequestRepository;
import com.posadvance.platform.workflow.internal.persistence.WorkflowDispatchRepository;
import com.posadvance.platform.workflow.internal.persistence.WorkflowInbox;
import com.posadvance.platform.workflow.internal.persistence.WorkflowInboxRepository;

import com.posadvance.platform.workflow.api.WorkflowBridgeContracts.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.*;
import java.util.*;

/** Local transactions only. Network I/O belongs to the existing Camunda sidecar. */
@Service @RequiredArgsConstructor
public class WorkflowBridgeDelivery {
    private final WorkflowDispatchRepository deliveries;
    private final ApprovalRequestRepository requests;
    private final WorkflowInboxRepository inbox;
    private final WorkflowLifecycle lifecycle;
    private final WorkflowSubmission submission;
    private final ApprovalCanonical canonical;
    private final EntityManager em;
    @Transactional public List<Dispatch> claim() {
        var candidates=deliveries.findByStatusInOrderByCreatedAtAsc(List.of("READY","LEASED","UNKNOWN"),PageRequest.of(0,50));
        List<Dispatch> result=new ArrayList<>();Instant now=Instant.now();
        for(var candidate:candidates) {
            // All delivery paths lock Request -> Dispatch, never the inverse.
            var r=requests.lockById(candidate.getRequestId()).orElseThrow();em.refresh(r,LockModeType.PESSIMISTIC_WRITE);
            var d=deliveries.lockById(candidate.getDeliveryId()).orElseThrow();em.refresh(d,LockModeType.PESSIMISTIC_WRITE);
            if("DONE".equals(d.getStatus()) || (d.getLeaseUntil()!=null && d.getLeaseUntil().isAfter(now)) || d.getNextAttempt().isAfter(now))continue;
            if(Set.of("APPLIED","REJECTED","CANCELLED").contains(r.getStatus()) && !"CANCEL".equals(d.getKind())){d.setStatus("DONE");continue;}
            if (Set.of("PENDING_START", "AWAITING_TASK", "PENDING_APPROVAL", "DECISION_PENDING_COMPLETION",
                    "APPROVED_PENDING_APPLY").contains(r.getStatus()) && !"CANCEL".equals(d.getKind())
                    && submission.withdrawn(r) && !("START".equals(d.getKind()) && d.getAttempts() > 0
                        && r.getProcessInstanceKey() == null)) {
                d.setStatus("DONE");
                continue;
            }
            if ("CANCEL_REQUESTED".equals(r.getStatus())) {
                if ("CANCEL".equals(d.getKind()) && r.getProcessInstanceKey() == null) {
                    var start = deliveries.findByRequestIdAndKind(r.getRequestId(), "START");
                    if (start.isPresent() && start.get().getAttempts() > 0 && !"DONE".equals(start.get().getStatus())) {
                        continue; // Reconcile the in-flight start before addressing the engine instance.
                    }
                    r.setStatus("CANCELLED");
                    d.setStatus("DONE");
                    continue;
                }
                if (!"CANCEL".equals(d.getKind()) && !("START".equals(d.getKind()) && d.getAttempts() > 0
                        && r.getProcessInstanceKey() == null)) {
                    d.setStatus("DONE");
                    continue;
                }
            }
            boolean reconcile=d.getAttempts()>0;d.setAttempts(d.getAttempts()+1);d.setStatus("LEASED");d.setLeaseToken(UUID.randomUUID().toString());d.setLeaseUntil(now.plusSeconds(60));
            result.add(new Dispatch(d.getDeliveryId(),d.getLeaseToken(),r.getRequestId(),d.getKind(),reconcile,Objects.requireNonNullElse(r.getProcessDefinitionKey(),0L),r.getProcessInstanceKey(),r.getUserTaskKey(),r.getDecisionRef(),r.getDecision(),r.getClaimedBy()));
            if(result.size()==10)break;
        }return result;
    }
    @Transactional public Result witness(Witness proof) {
        if (proof == null || proof.witnessId() == null || proof.witnessId().length() > 128
                || proof.requestId() == null || proof.deliveryId() == null) throw conflict();
        var observed = requests.findById(proof.requestId()).orElseThrow(WorkflowBridgeDelivery::conflict);
        if ("WORKING_RENEWAL".equals(observed.getCommandType()) && "REJECT".equals(observed.getDecision())
                && "DECISION_PENDING_COMPLETION".equals(observed.getStatus()) && "COMPLETED".equals(proof.outcome())
                && !inbox.existsById(proof.witnessId()) && !submission.withdrawn(observed)) {
            var delivery = deliveries.findById(proof.deliveryId()).orElseThrow(WorkflowBridgeDelivery::conflict);
            if (!observed.getRequestId().equals(delivery.getRequestId()) || !"COMPLETE".equals(delivery.getKind())) throw conflict();
            // Acquire branch and participant locks before Request -> Dispatch -> Renewal.
            return submission.withinRenewalRejection(observed, lifecycle.requester(observed), () -> recordWitness(proof, true));
        }
        return recordWitness(proof, false);
    }

    private Result recordWitness(Witness proof, boolean renewalRejectionFenced) {
        var r=requests.lockById(proof.requestId()).orElseThrow();em.refresh(r,LockModeType.PESSIMISTIC_WRITE);
        String hash=ApprovalCanonical.hash(canonical.json(proof));var old=inbox.findById(proof.witnessId());
        if(old.isPresent()){if(!hash.equals(old.get().getPayloadHash()) || !r.getRequestId().equals(old.get().getRequestId()))throw conflict();return new Result(r.getRequestId(),r.getStatus());}
        var d=deliveries.lockById(proof.deliveryId()).orElseThrow();em.refresh(d,LockModeType.PESSIMISTIC_WRITE);
        if(!r.getRequestId().equals(d.getRequestId()) || !Objects.equals(proof.leaseToken(),d.getLeaseToken()) || d.getLeaseUntil()==null || !d.getLeaseUntil().isAfter(Instant.now()) || !"LEASED".equals(d.getStatus()))throw conflict();
        if("UNKNOWN".equals(proof.outcome())) {d.setStatus("UNKNOWN");d.setLeaseUntil(null);d.setNextAttempt(Instant.now().plusSeconds(30));}
        else {
            if(!Objects.equals(r.getProcessDefinitionKey(),proof.definitionKey()))throw conflict();
            switch(d.getKind()) {
                case "START" -> {
                    if(proof.processInstanceKey()==null || proof.processInstanceKey()<=0 || proof.userTaskKey()==null || proof.userTaskKey()<=0 || !"approval".equals(proof.elementId()) || !"CREATED".equals(proof.taskState()) || !"TASK_READY".equals(proof.outcome()))throw conflict();
                    if(r.getProcessInstanceKey()!=null && !r.getProcessInstanceKey().equals(proof.processInstanceKey()))throw conflict();
                    r.setProcessInstanceKey(proof.processInstanceKey());r.setUserTaskKey(proof.userTaskKey());
                    if ("PENDING_START".equals(r.getStatus()) && !submission.withdrawn(r)) {
                        r.setStatus("PENDING_APPROVAL");
                    }
                }
                case "ASSIGN" -> {task(r,proof);if(!"ASSIGNED".equals(proof.outcome()) || !Objects.equals(r.getClaimedBy(),proof.assignee()))throw conflict();}
                case "COMPLETE" -> {
                    task(r,proof);
                    boolean withdrawn = submission.withdrawn(r);
                    if ((!withdrawn && !"DECISION_PENDING_COMPLETION".equals(r.getStatus()))
                            || !"COMPLETED".equals(proof.outcome()) || !"COMPLETED".equals(proof.taskState())
                            || !Objects.equals(r.getDecisionRef(), proof.decisionRef())
                            || !Objects.equals(r.getDecision(), proof.decision())
                            || !Objects.equals(r.getApproverUserId(), proof.assignee())) throw conflict();
                    if (!withdrawn) {
                        if ("WORKING_RENEWAL".equals(r.getCommandType()) && "REJECT".equals(r.getDecision())
                                && !renewalRejectionFenced) throw conflict();
                        r.setStatus("APPROVE".equals(r.getDecision()) ? "APPROVED_PENDING_APPLY" : "REJECTED");
                    }
                    submission.event(r, lifecycle.requester(r),
                            withdrawn ? "WITHDRAWN_TASK_COMPLETION_VERIFIED" : "TASK_COMPLETION_VERIFIED", proof.witnessId());
                }
                case "CANCEL" -> {if(!"CANCELLED".equals(proof.outcome()) || !Objects.equals(r.getProcessInstanceKey(),proof.processInstanceKey()))throw conflict();if("CANCEL_REQUESTED".equals(r.getStatus()))r.setStatus("CANCELLED");}
                default -> throw conflict();
            }
            d.setStatus("DONE");d.setLeaseUntil(null);
        }
        var entry=new WorkflowInbox();entry.setMessageId(proof.witnessId());entry.setRequestId(r.getRequestId());entry.setPayloadHash(hash);entry.setReceivedAt(Instant.now());inbox.save(entry);return new Result(r.getRequestId(),r.getStatus());
    }
    private void task(ApprovalRequest r,Witness p){if(!Objects.equals(r.getProcessInstanceKey(),p.processInstanceKey()) || !Objects.equals(r.getUserTaskKey(),p.userTaskKey()) || !"approval".equals(p.elementId()))throw conflict();}
    private static RuntimeException conflict(){return WorkflowSubmission.error("WORKFLOW_WITNESS_CONFLICT",HttpStatus.CONFLICT);}
}
