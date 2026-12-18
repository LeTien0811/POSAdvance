package com.posadvance.platform.IdentityProvisioning.dto;

/** Explicit wire mirror of the Core Store-owned source protocol. */
public final class NativeIdentitySourceContracts {
    private NativeIdentitySourceContracts() {
    }

    public record Claim(String keycloakUserId) {
    }

    public record Lease(String keycloakUserId, long revision, boolean roleRequired, String token, String phase) {
        @Override
        public String toString() {
            return "IdentityLease[redacted]";
        }
    }

    public record Attempt(String keycloakUserId, long revision, String token) {
        @Override
        public String toString() {
            return "IdentityAttempt[redacted]";
        }
    }

    public record Completion(String keycloakUserId, long revision, String token, boolean observedPresent,
            boolean mutationCompleted, String operationReference) {
        @Override
        public String toString() {
            return "IdentityCompletion[redacted]";
        }
    }

    public record Result(String keycloakUserId, long revision, String state) {
    }

    public record Snapshot(String keycloakUserId, long revision, boolean roleRequired, long synchronizedRevision,
            String phase) {
    }

    public record DesiredEvent(String eventId, String keycloakUserId, long revision, boolean roleRequired,
            String role) {
    }
}
