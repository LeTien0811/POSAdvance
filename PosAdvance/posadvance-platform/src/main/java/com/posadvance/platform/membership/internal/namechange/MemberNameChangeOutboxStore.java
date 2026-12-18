package com.posadvance.platform.membership.internal.namechange;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Lưu trữ outbox đổi tên. Claim và ghi outcome chạy trong transaction ngắn
 * riêng; việc gọi Keycloak nằm hoàn toàn ngoài transaction.
 */
interface MemberNameChangeOutboxStore {

    record ClaimedNameChange(
            UUID outboxId,
            String membershipId,
            String subject,
            long nameChangeSeq,
            String oldFirstName,
            String oldLastName,
            String newFirstName,
            String newLastName,
            int attemptCount,
            String actorMembershipId,
            String reason,
            String correlationId,
            UUID claimToken,
            String actorDomain) {

        ClaimedNameChange(UUID outboxId, String membershipId, String subject,
                long nameChangeSeq, String oldFirstName, String oldLastName,
                String newFirstName, String newLastName, int attemptCount,
                String actorMembershipId, String reason, String correlationId,
                UUID claimToken) {
            this(outboxId, membershipId, subject, nameChangeSeq, oldFirstName, oldLastName,
                    newFirstName, newLastName, attemptCount, actorMembershipId, reason,
                    correlationId, claimToken, "SYSTEM");
        }
    }

    List<ClaimedNameChange> claimBatch(int limit, Duration lease);

    /** Trả false nếu claim đã mất (rollback toàn bộ, không ghi gì). */
    boolean markSynced(ClaimedNameChange claim);

    void markTransientFailure(ClaimedNameChange claim, String errorCode, Duration retryDelay, boolean exhausted);

    void markPermanentFailure(ClaimedNameChange claim, String errorCode);

    /** Nhả claim mà không tăng attempt (abort batch do lỗi auth hạ tầng). */
    void releaseClaim(ClaimedNameChange claim);
}
