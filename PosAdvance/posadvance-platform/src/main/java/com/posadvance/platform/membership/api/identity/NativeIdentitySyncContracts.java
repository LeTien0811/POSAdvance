package com.posadvance.platform.membership.api.identity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Hợp đồng máy; token lease không đưa vào log. */
public final class NativeIdentitySyncContracts {
    private NativeIdentitySyncContracts() { }
    public record Claim(@NotBlank String keycloakUserId) { }
    public record Lease(String keycloakUserId, long revision, boolean roleRequired, String token, String phase) {
        @Override public String toString() { return "NativeIdentityLease[redacted]"; }
    }
    public record Attempt(@NotBlank String keycloakUserId, @Positive long revision, @NotBlank String token) {
        @Override public String toString() { return "NativeIdentityAttempt[redacted]"; }
    }
    public record Completion(@NotBlank String keycloakUserId, @Positive long revision, @NotBlank String token,
            boolean observedPresent, boolean mutationCompleted, @NotBlank @Size(max = 128) String operationReference) {
        @Override public String toString() { return "NativeIdentityCompletion[redacted]"; }
    }
    public record Snapshot(String keycloakUserId, long revision, boolean roleRequired, long synchronizedRevision, String phase) { }
    public record Result(String keycloakUserId, long revision, String state) { }
}
