package com.example.GateWayFintech.session;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.web.server.WebSessionServerOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.session.ReactiveSessionRepository;
import org.springframework.session.data.redis.ReactiveRedisIndexedSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * MB-05: làm mới JWT trong mọi phiên Redis của một subject sau khi tên
 * đồng bộ SYNCED ở Core. Dùng refresh token của chính phiên, giữ nguyên
 * session id/cookie/thuộc tính phiên. Không bao giờ hủy session khi
 * refresh thất bại (kể cả invalid_grant do rotation) và không log token.
 */
@Service
public class SessionTokenRefresher {

    private static final Logger log = LoggerFactory.getLogger(SessionTokenRefresher.class);

    // Khớp thuộc tính phiên của WebSessionServerOAuth2AuthorizedClientRepository.
    static final String AUTHORIZED_CLIENTS_ATTR =
            WebSessionServerOAuth2AuthorizedClientRepository.class.getName() + ".AUTHORIZED_CLIENTS";

    public enum Outcome {
        REFRESHED, SKIPPED_NO_REFRESH_TOKEN, SKIPPED_INVALID_REFRESH_TOKEN, FAILED_TRANSIENT,
        FAILED_CORRUPT_SESSION
    }

    public record RefreshResult(String subject, String correlationId, int sessions,
            List<String> outcomes) {
    }

    record TokenResponse(String accessToken, long expiresInSeconds, String refreshToken,
            Set<String> scopes) {
    }

    /** Cổng gọi token endpoint, tách để test không cần Keycloak thật. */
    interface TokenEndpoint {
        Mono<TokenResponse> refresh(ClientRegistration registration, String refreshToken);
    }

    private final ReactiveRedisIndexedSessionRepository sessions;
    private final TokenEndpoint tokenEndpoint;

    // Hai constructor (Spring + test) nên phải chỉ rõ constructor Spring dùng,
    // nếu không Spring sẽ tìm default constructor không tồn tại.
    @Autowired
    public SessionTokenRefresher(ReactiveRedisIndexedSessionRepository sessions) {
        this(sessions, webClientTokenEndpoint());
    }

    SessionTokenRefresher(ReactiveRedisIndexedSessionRepository sessions, TokenEndpoint tokenEndpoint) {
        this.sessions = sessions;
        this.tokenEndpoint = tokenEndpoint;
    }

    public Mono<RefreshResult> refreshSessionsForSubject(String subject, String correlationId) {
        return sessions.findByPrincipalName(subject)
                .flatMapMany(map -> Flux.fromIterable(map.values()))
                .flatMap(session -> refreshSession(session, correlationId), 4)
                .collectList()
                .map(outcomes -> {
                    List<String> names = outcomes.stream().map(Enum::name).toList();
                    log.info("session-refresh subject={} correlation={} sessions={} outcomes={}",
                            subject, correlationId, names.size(), names);
                    return new RefreshResult(subject, correlationId, names.size(), names);
                })
                // Hash zombie làm hỏng findByPrincipalName của cả
                // subject: phân loại outcome riêng để worker biết
                // chưa refresh được phiên nào (không nuốt thành
                // success rỗng, không 500 trần). Mapper an toàn ở
                // RedisSessionConfig xóa zombie khi đọc; lỗi khác
                // vẫn lan lên như cũ. invalid_grant vẫn chỉ skip
                // từng phiên ở classify(), không hủy session.
                .onErrorResume(ex -> {
                    if (!CorruptSessionErrors.isCorrupt(ex)) {
                        return Mono.error(ex);
                    }
                    log.warn("session-refresh subject={} correlation={} "
                            + "outcome=FAILED_CORRUPT_SESSION type={}",
                            subject, correlationId, ex.getClass().getSimpleName());
                    return Mono.just(new RefreshResult(subject, correlationId, 0,
                            List.of(Outcome.FAILED_CORRUPT_SESSION.name())));
                });
    }

    private Mono<Outcome> refreshSession(
            ReactiveRedisIndexedSessionRepository.RedisSession session, String correlationId) {
        Map<String, OAuth2AuthorizedClient> clients = authorizedClients(session);
        if (clients.isEmpty()) {
            return Mono.just(Outcome.SKIPPED_NO_REFRESH_TOKEN);
        }
        // Mỗi phiên thường một registration (keycloak); xử lý tuần tự từng client.
        return Flux.fromIterable(new ArrayList<>(clients.values()))
                .concatMap(client -> refreshClient(session, clients, client, correlationId))
                .reduce(Outcome.SKIPPED_NO_REFRESH_TOKEN, SessionTokenRefresher::worst);
    }

    private Mono<Outcome> refreshClient(
            ReactiveRedisIndexedSessionRepository.RedisSession session,
            Map<String, OAuth2AuthorizedClient> clients,
            OAuth2AuthorizedClient client, String correlationId) {
        OAuth2RefreshToken refreshToken = client.getRefreshToken();
        if (refreshToken == null || refreshToken.getTokenValue() == null
                || refreshToken.getTokenValue().isBlank()) {
            return Mono.just(Outcome.SKIPPED_NO_REFRESH_TOKEN);
        }
        ClientRegistration registration = client.getClientRegistration();
        return tokenEndpoint.refresh(registration, refreshToken.getTokenValue())
                .flatMap(token -> {
                    Instant now = Instant.now();
                    OAuth2AccessToken access = new OAuth2AccessToken(
                            OAuth2AccessToken.TokenType.BEARER, token.accessToken(), now,
                            now.plusSeconds(Math.max(1, token.expiresInSeconds())),
                            token.scopes() == null || token.scopes().isEmpty()
                                    ? client.getAccessToken().getScopes() : token.scopes());
                    OAuth2RefreshToken nextRefresh = token.refreshToken() == null
                            || token.refreshToken().isBlank()
                            ? refreshToken
                            : new OAuth2RefreshToken(token.refreshToken(), now);
                    Map<String, OAuth2AuthorizedClient> updated = new HashMap<>(clients);
                    updated.put(registration.getRegistrationId(), new OAuth2AuthorizedClient(
                            registration, client.getPrincipalName(), access, nextRefresh));
                    session.setAttribute(AUTHORIZED_CLIENTS_ATTR, updated);
                    // save(session) nguyên tử: giữ session id, cookie, workspace/XSRF.
                    return sessions.save(session).thenReturn(Outcome.REFRESHED);
                })
                .onErrorResume(ex -> Mono.just(classify(ex, correlationId)));
    }

    static Outcome classify(Throwable ex, String correlationId) {
        if (CorruptSessionErrors.isCorrupt(ex)) {
            log.warn("session-refresh correlation={} outcome=FAILED_CORRUPT_SESSION",
                    correlationId);
            return Outcome.FAILED_CORRUPT_SESSION;
        }
        if (ex instanceof WebClientResponseException response) {
            String body = response.getResponseBodyAsString();
            if (body != null && body.contains("invalid_grant")) {
                // Rotation/trùng thời điểm refresh: thoát êm, không hủy session.
                log.warn("session-refresh correlation={} outcome=SKIPPED_INVALID_REFRESH_TOKEN",
                        correlationId);
                return Outcome.SKIPPED_INVALID_REFRESH_TOKEN;
            }
        }
        log.warn("session-refresh correlation={} outcome=FAILED_TRANSIENT type={}",
                correlationId, ex.getClass().getSimpleName());
        return Outcome.FAILED_TRANSIENT;
    }

    private static Outcome worst(Outcome a, Outcome b) {
        if (a == Outcome.FAILED_CORRUPT_SESSION
                || b == Outcome.FAILED_CORRUPT_SESSION) {
            return Outcome.FAILED_CORRUPT_SESSION;
        }
        if (a == Outcome.FAILED_TRANSIENT || b == Outcome.FAILED_TRANSIENT) {
            return Outcome.FAILED_TRANSIENT;
        }
        if (a == Outcome.REFRESHED || b == Outcome.REFRESHED) {
            return Outcome.REFRESHED;
        }
        return b;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, OAuth2AuthorizedClient> authorizedClients(
            ReactiveRedisIndexedSessionRepository.RedisSession session) {
        Object raw = session.getAttribute(AUTHORIZED_CLIENTS_ATTR);
        if (raw instanceof Map<?, ?> map) {
            Map<String, OAuth2AuthorizedClient> result = new HashMap<>();
            map.forEach((key, value) -> {
                if (key instanceof String id && value instanceof OAuth2AuthorizedClient client) {
                    result.put(id, client);
                }
            });
            return result;
        }
        return Map.of();
    }

    private static TokenEndpoint webClientTokenEndpoint() {
        WebClient webClient = WebClient.builder().build();
        return (registration, refreshToken) -> {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "refresh_token");
            form.add("refresh_token", refreshToken);
            WebClient.RequestBodySpec request = webClient.post()
                    .uri(registration.getProviderDetails().getTokenUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON);
            ClientAuthenticationMethod method = registration.getClientAuthenticationMethod();
            if (ClientAuthenticationMethod.CLIENT_SECRET_BASIC.equals(method)) {
                request = request.headers(headers -> headers.setBasicAuth(
                        registration.getClientId(), registration.getClientSecret()));
            } else {
                form.add("client_id", registration.getClientId());
                if (registration.getClientSecret() != null
                        && !registration.getClientSecret().isBlank()) {
                    form.add("client_secret", registration.getClientSecret());
                }
            }
            return request.body(BodyInserters.fromFormData(form))
                    .retrieve()
                    .bodyToMono(Map.class)
                    .timeout(Duration.ofSeconds(10))
                    .map(body -> new TokenResponse(
                            String.valueOf(body.get("access_token")),
                            body.get("expires_in") instanceof Number n ? n.longValue() : 300,
                            body.get("refresh_token") == null
                                    ? null : String.valueOf(body.get("refresh_token")),
                            body.get("scope") == null ? Set.of()
                                    : Set.of(String.valueOf(body.get("scope")).split(" "))));
        };
    }
}
