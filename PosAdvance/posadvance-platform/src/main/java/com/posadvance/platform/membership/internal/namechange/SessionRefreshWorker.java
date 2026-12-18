package com.posadvance.platform.membership.internal.namechange;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Worker phiên Core gọi HTTP nội bộ Gateway qua outbox dùng chung MB-05,
 * rẽ nhánh theo event_type (khóa/đình chỉ commit 3/4):
 * REFRESH -> POST /internal/session-refresh (làm mới JWT sau khi tên SYNCED),
 * REVOKE  -> POST /internal/session-revoke (xóa mọi phiên khi khóa/đình chỉ).
 * Chung shared secret, retry ngắn 3 lượt 5s/15s/45s rồi dừng; chốt chặn ở
 * Core (iat MB-01, ACCOUNT_LOCKED/ACCOUNT_SUSPENDED) vẫn bảo vệ dữ liệu
 * kể cả khi gọi Gateway thất bại. Không disable user ở Keycloak.
 * Bật bằng membership.session-refresh.enabled=true.
 */
@Component
@ConditionalOnProperty(name = "membership.session-refresh.enabled", havingValue = "true")
class SessionRefreshWorker {

    private static final Logger log = LoggerFactory.getLogger(SessionRefreshWorker.class);
    static final int MAX_ATTEMPTS = 3;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final String gatewayUrl;
    private final String internalToken;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();

    SessionRefreshWorker(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
            @Value("${membership.session-refresh.gateway-url:http://localhost:8080}") String gatewayUrl,
            @Value("${membership.session-refresh.internal-token:}") String internalToken) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.gatewayUrl = gatewayUrl.replaceAll("/+$", "");
        this.internalToken = internalToken == null ? "" : internalToken;
    }

    record ClaimedRefresh(UUID refreshId, String subject, String correlationId,
            Long nameChangeSeq, int attemptCount, UUID claimToken, String eventType) {
    }

    static final String EVENT_REFRESH = "REFRESH";
    static final String EVENT_REVOKE = "REVOKE";

    /** Đường Gateway theo loại sự kiện; loại lạ không được gọi bừa endpoint nào. */
    static String pathForEventType(String eventType) {
        return switch (eventType == null ? "" : eventType) {
            case EVENT_REFRESH -> "/internal/session-refresh";
            case EVENT_REVOKE -> "/internal/session-revoke";
            default -> throw new IllegalArgumentException(
                    "Unknown session outbox event_type: " + eventType);
        };
    }

    /**
     * REVOKE chỉ còn ý nghĩa khi member vẫn đang khóa/đình chỉ. Đã mở khóa,
     * gỡ đình chỉ hoặc đình chỉ đã hết hạn trước khi worker chạy thì bỏ qua
     * (không đá phiên đăng nhập hợp lệ mới); không còn bản ghi membership
     * thì vẫn thu hồi cho chắc. INACTIVE vòng đời thường không phải khóa
     * admin nên không thu hồi theo REVOKE của lần khóa đã được mở.
     */
    static boolean shouldRevoke(String status, String statusOrigin,
            Instant suspendedUntil, Instant now) {
        if (status == null) {
            return true;
        }
        if ("INACTIVE".equals(status)) {
            return "ADMIN_LOCK".equals(statusOrigin);
        }
        if ("SUSPENDED".equals(status)) {
            return suspendedUntil == null || suspendedUntil.isAfter(now);
        }
        return false;
    }

    /** Backoff retry refresh JWT: lượt 1 -> 5s, 2 -> 15s, 3 -> 45s rồi FAILED. */
    static Duration delayForAttempt(int attemptNumber) {
        return switch (attemptNumber) {
            case 1 -> Duration.ofSeconds(5);
            case 2 -> Duration.ofSeconds(15);
            default -> Duration.ofSeconds(45);
        };
    }

    @Scheduled(fixedDelayString = "${membership.session-refresh.delay-ms:5000}")
    public void poll() {
        List<ClaimedRefresh> batch;
        try {
            batch = claimBatch(20);
        } catch (RuntimeException ex) {
            log.warn("session-refresh claim failed: {}", ex.getClass().getSimpleName());
            return;
        }
        for (ClaimedRefresh claim : batch) {
            deliver(claim);
        }
    }

    private List<ClaimedRefresh> claimBatch(int limit) {
        return transactions.execute(status -> jdbc.query("""
                UPDATE membership_schema.member_session_refresh_outbox AS o
                SET claimed_at = clock_timestamp(), claim_token = gen_random_uuid(),
                    updated_at = clock_timestamp()
                WHERE o.refresh_id IN (
                    SELECT refresh_id FROM membership_schema.member_session_refresh_outbox
                    WHERE status = 'PENDING'
                      AND event_type IN ('REFRESH', 'REVOKE')
                      AND (next_attempt_at IS NULL OR next_attempt_at <= clock_timestamp())
                      AND (claimed_at IS NULL
                           OR claimed_at < clock_timestamp() - interval '2 minutes')
                    ORDER BY next_attempt_at NULLS FIRST, created_at
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED
                )
                RETURNING o.refresh_id, o.subject, o.correlation_id, o.name_change_seq,
                          o.attempt_count, o.claim_token, o.event_type
                """,
                (rs, row) -> new ClaimedRefresh(
                        rs.getObject("refresh_id", UUID.class),
                        rs.getString("subject"),
                        rs.getString("correlation_id"),
                        rs.getObject("name_change_seq", Long.class),
                        rs.getInt("attempt_count"),
                        rs.getObject("claim_token", UUID.class),
                        rs.getString("event_type")),
                limit));
    }

    private void deliver(ClaimedRefresh claim) {
        int attemptNumber = claim.attemptCount() + 1;
        try {
            if (EVENT_REVOKE.equals(claim.eventType()) && !stillLockedOrSuspended(claim)) {
                markDone(claim);
                log.info("session-revoke correlation={} result=SKIPPED_NOT_LOCKED",
                        claim.correlationId());
                return;
            }
            String body = "{\"subject\":\"" + escapeJson(claim.subject())
                    + "\",\"correlationId\":\"" + escapeJson(claim.correlationId())
                    + "\",\"nameChangeSeq\":"
                    + (claim.nameChangeSeq() == null ? "null" : claim.nameChangeSeq()) + "}";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(gatewayUrl + pathForEventType(claim.eventType())))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header("X-Internal-Token", internalToken)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = http.send(request,
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                markDone(claim);
                log.info("session-event type={} correlation={} result=DONE attempts={}",
                        claim.eventType(), claim.correlationId(), attemptNumber);
            } else {
                markRetryOrFailed(claim, "GATEWAY_HTTP_" + response.statusCode(), attemptNumber);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            markRetryOrFailed(claim, "INTERRUPTED", attemptNumber);
        } catch (Exception ex) {
            markRetryOrFailed(claim, ex.getClass().getSimpleName(), attemptNumber);
        }
    }

    private boolean stillLockedOrSuspended(ClaimedRefresh claim) {
        List<Object[]> rows = jdbc.query("""
                SELECT status, status_origin, suspended_until
                FROM membership_schema.membership WHERE subject = ?
                """,
                (rs, row) -> new Object[] { rs.getString("status"),
                        rs.getString("status_origin"),
                        rs.getTimestamp("suspended_until") },
                claim.subject());
        if (rows.isEmpty()) {
            return shouldRevoke(null, null, null, Instant.now());
        }
        Object[] row = rows.get(0);
        Timestamp until = (Timestamp) row[2];
        return shouldRevoke((String) row[0], (String) row[1],
                until == null ? null : until.toInstant(), Instant.now());
    }

    private void markDone(ClaimedRefresh claim) {
        transactions.executeWithoutResult(status -> jdbc.update("""
                UPDATE membership_schema.member_session_refresh_outbox
                SET status = 'DONE', attempt_count = attempt_count + 1, last_error = NULL,
                    next_attempt_at = NULL, claimed_at = NULL, claim_token = NULL,
                    updated_at = clock_timestamp()
                WHERE refresh_id = ? AND status = 'PENDING' AND claim_token = ?
                """, claim.refreshId(), claim.claimToken()));
    }

    private void markRetryOrFailed(ClaimedRefresh claim, String errorCode, int attemptNumber) {
        boolean exhausted = attemptNumber >= MAX_ATTEMPTS;
        transactions.executeWithoutResult(status -> jdbc.update("""
                UPDATE membership_schema.member_session_refresh_outbox
                SET status = ?, attempt_count = attempt_count + 1, last_error = ?,
                    next_attempt_at = CASE WHEN ? THEN NULL
                        ELSE clock_timestamp() + make_interval(secs => ?) END,
                    claimed_at = NULL, claim_token = NULL,
                    updated_at = clock_timestamp()
                WHERE refresh_id = ? AND status = 'PENDING' AND claim_token = ?
                """, exhausted ? "FAILED" : "PENDING", errorCode, exhausted,
                delayForAttempt(attemptNumber).toSeconds(),
                claim.refreshId(), claim.claimToken()));
        log.warn("session-event type={} correlation={} result={} error={} attempts={}",
                claim.eventType(), claim.correlationId(),
                exhausted ? "FAILED" : "RETRY", errorCode, attemptNumber);
    }

    private static String escapeJson(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
