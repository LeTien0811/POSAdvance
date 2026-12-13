package com.posadvance.platform.workflow.internal;

import com.posadvance.platform.workflow.internal.persistence.ApprovalRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.data.domain.PageRequest;
import java.util.List;
/** Maintenance is opt-in after migration/config verification; it never invents escalation authority. */
@Component @RequiredArgsConstructor @ConditionalOnProperty(name="workflow.maintenance.enabled",havingValue="true")
class WorkflowMaintenance {
    private final ApprovalRequestRepository requests;private final WorkflowLifecycle lifecycle;
    @Scheduled(fixedDelayString="${workflow.maintenance.delay-ms:30000}") public void expire(){for(var r:requests.findDue(List.of("PENDING_START","AWAITING_TASK","PENDING_APPROVAL"),java.time.Instant.now(),PageRequest.of(0,100)))lifecycle.expireDue(r.getRequestId());}
}
