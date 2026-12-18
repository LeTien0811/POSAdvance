package com.example.GateWayFintech.session;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import reactor.core.publisher.Mono;

/**
 * Endpoint phiên nội bộ Core -> Gateway, xác thực shared secret header
 * X-Internal-Token; chưa cấu hình secret thì trả 503, không mở endpoint.
 * Payload chỉ subject/correlation(/seq), không chứa token/session id.
 * MB-05: POST /internal/session-refresh làm mới JWT sau khi tên SYNCED.
 * Khóa/đình chỉ (commit 3/4): POST /internal/session-revoke xóa mọi phiên
 * Redis của subject, idempotent (không có phiên nào vẫn 200).
 */
@RestController
public class InternalSessionRefreshController {

    public record RefreshRequest(String subject, String correlationId, Long nameChangeSeq) {
    }

    public record RevokeRequest(String subject, String correlationId, Long nameChangeSeq) {
    }

    private final SessionTokenRefresher refresher;
    private final SessionRevoker revoker;
    private final String internalToken;

    public InternalSessionRefreshController(SessionTokenRefresher refresher,
            SessionRevoker revoker,
            @Value("${app.internal.session-refresh-token:}") String internalToken) {
        this.refresher = refresher;
        this.revoker = revoker;
        this.internalToken = internalToken == null ? "" : internalToken;
    }

    @PostMapping("/internal/session-refresh")
    public Mono<ResponseEntity<?>> refresh(
            @RequestHeader(value = "X-Internal-Token", required = false) String token,
            @RequestBody RefreshRequest request) {
        ResponseEntity<?> rejected = rejectIfUnauthorized(token,
                request == null ? null : request.subject());
        if (rejected != null) {
            return Mono.just(rejected);
        }
        return refresher.refreshSessionsForSubject(request.subject().trim(),
                        request.correlationId())
                .map(result -> ResponseEntity.accepted().body((Object) result));
    }

    // Thu hồi phiên khi khóa/đình chỉ: xóa mọi phiên Redis của subject.
    // Idempotent: không còn phiên nào vẫn 200 để worker Core dừng retry.
    // Không disable user ở Keycloak (quyết định Owner 2026-12-19).
    @PostMapping("/internal/session-revoke")
    public Mono<ResponseEntity<?>> revoke(
            @RequestHeader(value = "X-Internal-Token", required = false) String token,
            @RequestBody RevokeRequest request) {
        ResponseEntity<?> rejected = rejectIfUnauthorized(token,
                request == null ? null : request.subject());
        if (rejected != null) {
            return Mono.just(rejected);
        }
        return revoker.revokeSessionsForSubject(request.subject().trim(),
                        request.correlationId())
                .map(result -> ResponseEntity.ok().body((Object) result));
    }

    // Chung một shared secret app.internal.session-refresh-token cho cả
    // refresh lẫn revoke; so sánh hằng-thời-gian, không log token.
    private ResponseEntity<?> rejectIfUnauthorized(String token, String subject) {
        if (internalToken.isBlank()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body("SESSION_REFRESH_NOT_CONFIGURED");
        }
        if (token == null || !MessageDigest.isEqual(
                internalToken.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("SESSION_REFRESH_FORBIDDEN");
        }
        if (subject == null || subject.isBlank()) {
            return ResponseEntity.badRequest().body("SUBJECT_REQUIRED");
        }
        return null;
    }
}
