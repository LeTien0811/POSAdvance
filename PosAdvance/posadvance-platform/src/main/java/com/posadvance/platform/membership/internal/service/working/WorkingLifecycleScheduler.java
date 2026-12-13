package com.posadvance.platform.membership.internal.service.working;

import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingRenewalRepository;
import com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
class WorkingLifecycleScheduler {
    private static final PageRequest BATCH = PageRequest.of(0, 100);

    private final MemberWorkingContextRepository workings;
    private final MemberWorkingWriteApiImpl writer;
    private final MemberWorkingRenewalRepository renewals;
    private final WorkingRenewalService renewalService;

    @Scheduled(cron = "${membership.working.scheduler.cron:0 * * * * *}", zone = "UTC")
    void reconcileDueWork() {
        Instant asOf = Instant.now();
        var approved = WorkingRenewalStatus.APPROVED;
        for (String zone : renewals.findTimeZones(approved)) {
            LocalDate day = localDate(asOf, zone);
            if (day != null) process(cursor -> renewals.findDueIds(approved, zone, day, cursor, BATCH),
                    id -> renewalService.applyScheduledRenewal(id, asOf));
        }
        for (String zone : workings.findCurrentTimeZones()) {
            LocalDate day = localDate(asOf, zone);
            if (day != null) process(cursor -> workings.findDueIds(zone, day, cursor, BATCH),
                    id -> writer.applyScheduledTransition(id, asOf));
        }
    }

    private LocalDate localDate(Instant asOf, String zone) {
        try {
            return asOf.atZone(ZoneId.of(zone)).toLocalDate();
        } catch (DateTimeException ex) {
            log.warn("Working lifecycle skipped an invalid stored timezone");
            return null;
        }
    }

    private void process(Function<String, List<String>> fetch, Consumer<String> transition) {
        String cursor = "";
        while (true) {
            var ids = fetch.apply(cursor);
            for (String id : ids) {
                try {
                    transition.accept(id);
                } catch (RuntimeException ex) {
                    log.warn("Working lifecycle transition will retry resourceId={} failureType={}",
                            id, ex.getClass().getSimpleName());
                }
            }
            if (ids.size() < BATCH.getPageSize()) return;
            cursor = ids.getLast();
        }
    }
}
