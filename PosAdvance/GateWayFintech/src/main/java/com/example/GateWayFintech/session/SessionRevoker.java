package com.example.GateWayFintech.session;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.session.data.redis.ReactiveRedisIndexedSessionRepository;
import org.springframework.stereotype.Service;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Khóa/đình chỉ member (commit 3/4): xóa mọi phiên Redis của một subject
 * (principal) qua indexed repository, để phiên BFF đang đăng nhập không
 * thao tác tiếp được. Idempotent: subject không còn phiên nào vẫn thành
 * công với sessionsRevoked = 0, gọi lại lần hai không lỗi. Không disable
 * user ở Keycloak và không log raw token/session id (chỉ subject,
 * correlation và số phiên đã xóa).
 */
@Service
public class SessionRevoker {

    private static final Logger log = LoggerFactory.getLogger(SessionRevoker.class);

    public record RevokeResult(String subject, String correlationId, int sessionsRevoked) {
    }

    private final ReactiveRedisIndexedSessionRepository sessions;

    public SessionRevoker(ReactiveRedisIndexedSessionRepository sessions) {
        this.sessions = sessions;
    }

    public Mono<RevokeResult> revokeSessionsForSubject(String subject, String correlationId) {
        return sessions.findByPrincipalName(subject)
                // Key của map là session id: chỉ dùng để xóa, không log ra.
                .flatMapMany(map -> Flux.fromIterable(map.keySet()))
                .flatMap(sessionId -> sessions.deleteById(sessionId).thenReturn(1), 4)
                .reduce(0, Integer::sum)
                .map(revoked -> {
                    log.info("session-revoke subject={} correlation={} sessionsRevoked={}",
                            subject, correlationId, revoked);
                    return new RevokeResult(subject, correlationId, revoked);
                })
                // Hash zombie làm findByPrincipalName lỗi: chưa xóa
                // được phiên lành nào nên tuyệt đối không trả 200;
                // giữ lỗi lan lên thành 5xx để worker retry sau khi
                // mapper an toàn/Owner dọn zombie. Chỉ log nguyên
                // nhân phân loại, không log session id/token.
                .onErrorResume(ex -> {
                    log.warn("session-revoke subject={} correlation={} failed "
                            + "corruptSession={} type={}",
                            subject, correlationId,
                            CorruptSessionErrors.isCorrupt(ex),
                            ex.getClass().getSimpleName());
                    return Mono.error(ex);
                });
        // Lỗi xóa giữa chừng lan lên thành 5xx để worker Core retry;
        // lần retry chỉ còn phiên chưa xóa nên vẫn idempotent.
    }
}
