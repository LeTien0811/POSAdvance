package com.posadvance.platform.membership.internal.namechange;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.posadvance.platform.membership.internal.namechange.MemberNameChangeOutboxStore.ClaimedNameChange;

class MemberNameChangePollerTest {

    private ClaimedNameChange claim(int attemptCount) {
        return new ClaimedNameChange(UUID.randomUUID(), "member-1", "subject-1", 1L,
                "Cu", "Nguyen", "Moi", "Tran", attemptCount, "actor-1", "ly do", "corr-1",
                UUID.randomUUID());
    }

    private static final class FakeStore implements MemberNameChangeOutboxStore {
        List<ClaimedNameChange> batch = List.of();
        final List<String> events = new ArrayList<>();

        public List<ClaimedNameChange> claimBatch(int limit, Duration lease) {
            return batch;
        }

        public boolean markSynced(ClaimedNameChange claim) {
            events.add("SYNCED");
            return true;
        }

        public void markTransientFailure(ClaimedNameChange claim, String errorCode,
                                         Duration retryDelay, boolean exhausted) {
            events.add("TRANSIENT:" + errorCode + ":" + exhausted);
        }

        public void markPermanentFailure(ClaimedNameChange claim, String errorCode) {
            events.add("FAILED:" + errorCode);
        }

        public void releaseClaim(ClaimedNameChange claim) {
            events.add("RELEASED");
        }
    }

    @Test
    void syncedPath() {
        FakeStore store = new FakeStore();
        store.batch = List.of(claim(0));
        new MemberNameChangePoller(store, (s, f, l) -> { }, 20, 120000).poll();
        assertEquals(List.of("SYNCED"), store.events);
    }

    @Test
    void authFailureAbortsBatchAndReleasesRest() {
        FakeStore store = new FakeStore();
        store.batch = List.of(claim(0), claim(0), claim(0));
        KeycloakNameUpdatePort port = (s, f, l) -> {
            throw new TransientNameSyncException("KEYCLOAK_HTTP_401", true, null, null);
        };
        new MemberNameChangePoller(store, port, 20, 120000).poll();
        assertEquals(List.of("TRANSIENT:KEYCLOAK_HTTP_401:false", "RELEASED", "RELEASED"), store.events);
    }

    @Test
    void permanentFailureAndExhaustion() {
        FakeStore store = new FakeStore();
        store.batch = List.of(claim(0));
        new MemberNameChangePoller(store, (s, f, l) -> {
            throw new PermanentNameSyncException("KEYCLOAK_HTTP_404", null);
        }, 20, 120000).poll();
        assertEquals(List.of("FAILED:KEYCLOAK_HTTP_404"), store.events);

        FakeStore exhaustedStore = new FakeStore();
        exhaustedStore.batch = List.of(claim(4));
        new MemberNameChangePoller(exhaustedStore, (s, f, l) -> {
            throw new TransientNameSyncException("KEYCLOAK_HTTP_503", false, null, null);
        }, 20, 120000).poll();
        assertEquals(List.of("TRANSIENT:KEYCLOAK_HTTP_503:true"), exhaustedStore.events);
    }

    @Test
    void backoffWithinJitterBoundsAndRetryAfterWins() {
        for (int i = 0; i < 50; i++) {
            long first = NameChangeBackoffPolicy.delayForAttempt(1, null).toSeconds();
            assertTrue(first >= 24 && first <= 36, "first=" + first);
        }
        assertEquals(3600, NameChangeBackoffPolicy.delayForAttempt(1, 3600L).toSeconds());
        assertEquals(7200, NameChangeBackoffPolicy.delayForAttempt(1, 99999L).toSeconds());
        assertTrue(NameChangeBackoffPolicy.exhausted(5));
    }
}
