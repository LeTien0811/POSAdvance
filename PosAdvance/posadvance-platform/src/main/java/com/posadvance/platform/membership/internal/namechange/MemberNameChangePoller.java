package com.posadvance.platform.membership.internal.namechange;

import java.time.Duration;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.posadvance.platform.membership.internal.namechange.MemberNameChangeOutboxStore.ClaimedNameChange;

/**
 * Poller nội bộ Core đồng bộ tên sang Keycloak, độc lập Kafka.
 * Bật bằng membership.name-change.poller.enabled=true.
 * Gọi Keycloak hoàn toàn ngoài DB transaction.
 */
@Component
@ConditionalOnProperty(name = "membership.name-change.poller.enabled", havingValue = "true")
class MemberNameChangePoller {

    private static final Logger log = LoggerFactory.getLogger(MemberNameChangePoller.class);

    private final MemberNameChangeOutboxStore store;
    private final KeycloakNameUpdatePort keycloakNames;
    private final int batchSize;
    private final Duration lease;

    MemberNameChangePoller(MemberNameChangeOutboxStore store, KeycloakNameUpdatePort keycloakNames,
                           @Value("${membership.name-change.poller.batch-size:20}") int batchSize,
                           @Value("${membership.name-change.poller.lease-ms:120000}") long leaseMs) {
        this.store = store;
        this.keycloakNames = keycloakNames;
        this.batchSize = batchSize;
        this.lease = Duration.ofMillis(leaseMs);
    }

    @Scheduled(fixedDelayString = "${membership.name-change.poller.delay-ms:5000}")
    public void poll() {
        List<ClaimedNameChange> batch;
        try {
            batch = store.claimBatch(batchSize, lease);
        } catch (RuntimeException ex) {
            log.warn("name-change poller claim failed: {}", ex.getClass().getSimpleName());
            return;
        }
        for (int i = 0; i < batch.size(); i++) {
            ClaimedNameChange claim = batch.get(i);
            try {
                keycloakNames.updateName(claim.subject(), claim.newFirstName(), claim.newLastName());
                boolean recorded = store.markSynced(claim);
                log.info("name-change outbox={} seq={} result={} attempts={}",
                        claim.outboxId(), claim.nameChangeSeq(),
                        recorded ? "SYNCED" : "CLAIM_LOST", claim.attemptCount() + 1);
            } catch (PermanentNameSyncException ex) {
                store.markPermanentFailure(claim, ex.errorCode());
                log.info("name-change outbox={} seq={} result=FAILED error={}",
                        claim.outboxId(), claim.nameChangeSeq(), ex.errorCode());
            } catch (TransientNameSyncException ex) {
                int attemptNumber = claim.attemptCount() + 1;
                boolean exhausted = NameChangeBackoffPolicy.exhausted(attemptNumber);
                store.markTransientFailure(claim, ex.errorCode(),
                        NameChangeBackoffPolicy.delayForAttempt(attemptNumber, ex.retryAfterSeconds()),
                        exhausted);
                log.info("name-change outbox={} seq={} result={} error={} attempts={}",
                        claim.outboxId(), claim.nameChangeSeq(),
                        exhausted ? "FAILED" : "RETRY", ex.errorCode(), attemptNumber);
                if (ex.authFailure()) {
                    // Credential admin trục trặc: abort phần còn lại của batch,
                    // nhả claim không tăng attempt để tránh FAILED hàng loạt.
                    for (int j = i + 1; j < batch.size(); j++) {
                        store.releaseClaim(batch.get(j));
                    }
                    log.warn("name-change poller aborted batch after auth failure error={}", ex.errorCode());
                    return;
                }
            } catch (RuntimeException ex) {
                // Một bản ghi lỗi không chặn các bản ghi còn lại, không ném ra scheduler.
                log.warn("name-change outbox={} seq={} result=ERROR type={}",
                        claim.outboxId(), claim.nameChangeSeq(), ex.getClass().getSimpleName());
            }
        }
    }
}
