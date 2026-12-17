package com.example.GateWayFintech.security;

import java.net.URI;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.session.CookieWebSessionIdResolver;
import reactor.core.publisher.Mono;

/**
 * A1/A5: đăng nhập native qua system browser + one-time code, thu hồi phiên thiết bị hiện tại.
 * App không giữ token; session cookie BFF (SESSION, HttpOnly) là bằng chứng duy nhất.
 */
@RestController
@RequestMapping("/api/v1/auth/mobile")
public class MobileAuthController {
    private final MobileOneTimeCodeService codes;
    private final boolean secureCookie;

    public MobileAuthController(MobileOneTimeCodeService codes,
            @Value("${app.cookies.secure:false}") boolean secureCookie) {
        this.codes = codes;
        this.secureCookie = secureCookie;
    }

    public record ExchangeRequest(String code, String state, String codeVerifier) {
    }

    /** App mở URL này bằng system browser; state do app sinh và giữ để đối chiếu callback. */
    @GetMapping("/start")
    public Mono<ResponseEntity<Void>> start(@RequestParam String state,
            @RequestParam(name = "code_challenge") String codeChallenge,
            @RequestParam(name = "code_challenge_method", defaultValue = "S256") String method,
            ServerWebExchange exchange) {
        if (state == null || state.length() < 16 || state.length() > 128
                || !"S256".equals(method) || !MobileOneTimeCodeService.isValidChallenge(codeChallenge)) {
            return Mono.just(ResponseEntity.badRequest().build());
        }
        return exchange.getSession().flatMap(session -> {
            session.getAttributes().put(MobileOneTimeCodeService.STATE_SESSION_KEY, state);
            session.getAttributes().put(MobileOneTimeCodeService.CHALLENGE_SESSION_KEY, codeChallenge);
            return session.save().thenReturn(ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create("/oauth2/authorization/keycloak")).<Void>build());
        });
    }

    /** Đổi code một lần lấy cookie SESSION của phiên BFF đã đăng nhập trong browser. */
    @PostMapping("/exchange")
    public Mono<ResponseEntity<Map<String, Object>>> exchange(@RequestBody ExchangeRequest request,
            ServerWebExchange exchange) {
        if (request == null) {
            return Mono.just(unauthorized());
        }
        return codes.redeem(request.code(), request.state(), request.codeVerifier())
                .map(sessionId -> {
                    // Dùng đúng resolver của Spring Session để encode session id
                    // (mặc định Base64) — set raw sessionId sẽ không đọc lại được.
                    CookieWebSessionIdResolver resolver = new CookieWebSessionIdResolver();
                    resolver.setCookieName("SESSION");
                    resolver.setCookiePath("/");
                    resolver.setCookieMaxAge(java.time.Duration.ofDays(30));
                    resolver.setCookieCustomizer(builder -> builder
                            .httpOnly(true).sameSite("Lax").secure(secureCookie));
                    resolver.setSessionId(exchange, sessionId);
                    return ResponseEntity.ok(Map.<String, Object>of("authenticated", true));
                })
                .defaultIfEmpty(unauthorized());
    }

    /** A5: thu hồi phiên của thiết bị hiện tại (invalidate session + xoá cookie). */
    @DeleteMapping("/session")
    public Mono<ResponseEntity<Map<String, Object>>> revokeCurrentSession(ServerWebExchange exchange) {
        return exchange.getSession().flatMap(session -> session.invalidate())
                .then(Mono.defer(() -> {
                    exchange.getResponse().addCookie(ResponseCookie.from("SESSION", "")
                            .httpOnly(true).sameSite("Lax").path("/").secure(secureCookie).maxAge(0).build());
                    exchange.getResponse().addCookie(ResponseCookie.from("XSRF-TOKEN", "")
                            .httpOnly(false).sameSite("Lax").path("/").secure(secureCookie).maxAge(0).build());
                    return Mono.just(ResponseEntity.ok(Map.<String, Object>of("revoked", true)));
                }));
    }

    private static ResponseEntity<Map<String, Object>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("authenticated", false, "error", "MOBILE_CODE_INVALID_OR_EXPIRED"));
    }
}
