package com.posadvance.platform.membership.internal.service.working;

import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
class WorkingProgressScheduler {
    private record Digest(String group, String merchant, String store, String manager, LocalDate milestone, String zone) {}

    private final MemberWorkingContextRepository workings;
    private final WorkingProgressNotification notifications;
    private final ScopedPermissionApi permissions;
    private final com.posadvance.platform.membership.internal.repository.working.MemberWorkingRenewalRepository renewals;
    private final WorkingRenewalNotification renewalNotifications;
    private final com.posadvance.platform.workflow.api.WorkflowSourceReconciliationApi workflow;

    @Scheduled(cron = "${membership.working.signature-notifications.cron:0 */5 * * * *}", zone = "UTC")
    void enqueueSignatures() {
        reconcileRenewalNotifications(com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus.PENDING_SIGNATURE);
        reconcileRenewalNotifications(com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus.CANCELLED);
    }

    private void reconcileRenewalNotifications(com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus status) {
        String cursor = "";
        var page = PageRequest.of(0, 100);
        while (true) {
            var batch = renewals.findByStatusAndRenewalIdGreaterThanOrderByRenewalId(status, cursor, page);
            for (var renewal : batch) {
                String id = renewal.getRenewalId();
                if (status == com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus.PENDING_SIGNATURE) {
                    safely(id, () -> renewalNotifications.enqueueSignature(id));
                } else if (renewal.getContentHash() != null) {
                    safely(id, () -> workflow.reconcileSourceWithdrawal(RenewalApprovalExecution.COMMAND, id,
                            renewal.getContentHash()));
                }
            }
            if (batch.size() < page.getPageSize()) break;
            cursor = batch.getLast().getRenewalId();
        }
    }

    @Scheduled(cron = "${membership.working.notifications.cron:0 5 * * * *}", zone = "UTC")
    void enqueueProgress() {
        var now = Instant.now();
        var digests = new HashSet<Digest>();
        for (String zone : workings.findCurrentTimeZones()) {
            LocalDate today;
            try {
                today = now.atZone(ZoneId.of(zone)).toLocalDate();
            } catch (java.time.DateTimeException ex) {
                log.warn("Working notification skipped an invalid stored timezone");
                continue;
            }
            String cursor = "";
            var page = PageRequest.of(0, 100);
            while (true) {
                var candidates = workings.findDueProgress(zone, today, cursor, page);
                for (var work : candidates) {
                    safely(work.getWorkingId(), () -> notifications.enqueueMember(work.getWorkingId()));
                    safely(work.getWorkingId(), () -> {
                        var place = notifications.branch(work);
                        String group = place.merchantId() == null ? place.groupId() : null;
                        for (var manager : notifications.recipients(group, place.merchantId(), place.storeId())) {
                                if (!manager.membershipId().equals(work.getMemberId())
                                        && (permissions.allowed(manager, "STAFF_MANAGE")
                                                || permissions.allowed(manager, "MEMBER_MANAGE"))) {
                                    digests.add(new Digest(group, place.merchantId(), place.storeId(), manager.membershipId(),
                                            notifications.milestoneDate(work), zone));
                                }
                        }
                    });
                }
                if (candidates.size() < page.getPageSize()) break;
                cursor = candidates.getLast().getWorkingId();
            }
        }
        for (var digest : digests) {
            safely(digest.manager(), () -> notifications.enqueueDigest(digest.group(), digest.merchant(), digest.store(),
                    digest.manager(), digest.milestone(), digest.zone()));
        }
    }

    private void safely(String id, Runnable operation) {
        try {
            operation.run();
        } catch (RuntimeException ex) {
            log.warn("Working notification will retry sourceId={} failureType={}", id, ex.getClass().getSimpleName());
        }
    }
}
