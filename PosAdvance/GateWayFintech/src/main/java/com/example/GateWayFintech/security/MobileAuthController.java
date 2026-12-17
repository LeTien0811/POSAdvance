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

    public record ExchangeRequest(String code, String state) {
    }

    /** App mở URL này bằng system browser; state do app sinh và giữ để đối chiếu callback. */
    @GetMapping("/start")
    public Mono<ResponseEntity<Void>> start(@RequestParam String state, ServerWebExchange exchange) {
        if (state == null || state.length() < 16 || state.length() > 128) {
            return Mono.just(ResponseEntity.badRequest().build());
        }
        return exchange.getSession().flatMap(session -> {
            session.getAttributes().put(MobileOneTimeCodeService.STATE_SESSION_KEY, state);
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
        return codes.redeem(request.code(), request.state())
                .map(sessionId -> {
                    ResponseCookie cookie = ResponseCookie.from("SESSION", sessionId)
                            .httpOnly(true).sameSite("Lax").path("/").secure(secureCookie).build();
                    exchange.getResponse().addCookie(cookie);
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
                    return Mono.just(ResponseEntity.ok(Map.<String, Object>of("revoked", true)));
                }));
    }

    private static ResponseEntity<Map<String, Object>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("authenticated", false, "error", "MOBILE_CODE_INVALID_OR_EXPIRED"));
    }
}
