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
 * MB-05 phương án A: Core gọi HTTP nội bộ sau khi tên SYNCED.
 * Xác thực shared secret header X-Internal-Token; chưa cấu hình secret
 * thì trả 503, không mở endpoint. Payload chỉ subject/correlation/seq.
 */
@RestController
public class InternalSessionRefreshController {

    public record RefreshRequest(String subject, String correlationId, Long nameChangeSeq) {
    }

    private final SessionTokenRefresher refresher;
    private final String internalToken;

    public InternalSessionRefreshController(SessionTokenRefresher refresher,
            @Value("${app.internal.session-refresh-token:}") String internalToken) {
        this.refresher = refresher;
        this.internalToken = internalToken == null ? "" : internalToken;
    }

    @PostMapping("/internal/session-refresh")
    public Mono<ResponseEntity<?>> refresh(
            @RequestHeader(value = "X-Internal-Token", required = false) String token,
            @RequestBody RefreshRequest request) {
        if (internalToken.isBlank()) {
            return Mono.just(ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body("SESSION_REFRESH_NOT_CONFIGURED"));
        }
        if (token == null || !MessageDigest.isEqual(
                internalToken.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8))) {
            return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("SESSION_REFRESH_FORBIDDEN"));
        }
        if (request == null || request.subject() == null || request.subject().isBlank()) {
            return Mono.just(ResponseEntity.badRequest().body("SUBJECT_REQUIRED"));
        }
        return refresher.refreshSessionsForSubject(request.subject().trim(),
                        request.correlationId())
                .map(result -> ResponseEntity.accepted().body((Object) result));
    }
}
