package com.example.GateWayFintech.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

/**
 * A1: one-time code đổi lấy session BFF cho app native.
 * Chỉ lưu hash của code trong Redis, TTL ngắn, dùng một lần (getAndDelete).
 * Giá trị gồm sessionId + hash(state) để app phải chứng minh đúng state đã gửi.
 */
@Service
public class MobileOneTimeCodeService {
    public static final String STATE_SESSION_KEY = "MOBILE_AUTH_STATE";
    private static final String KEY_PREFIX = "mobile-auth-code:";
    private static final Duration TTL = Duration.ofMinutes(2);
    private final ReactiveStringRedisTemplate redis;
    private final SecureRandom random = new SecureRandom();

    public MobileOneTimeCodeService(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    public Mono<String> issue(String sessionId, String state) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String value = sessionId + "|" + sha256(state);
        return redis.opsForValue().set(KEY_PREFIX + sha256(code), value, TTL).thenReturn(code);
    }

    /** Trả sessionId nếu code còn hạn, chưa dùng và state khớp; ngược lại empty. */
    public Mono<String> redeem(String code, String state) {
        if (code == null || code.isBlank() || state == null || state.isBlank()) {
            return Mono.empty();
        }
        return redis.opsForValue().getAndDelete(KEY_PREFIX + sha256(code.trim()))
                .flatMap(value -> {
                    int sep = value.lastIndexOf('|');
                    if (sep <= 0) {
                        return Mono.empty();
                    }
                    String expectedStateHash = value.substring(sep + 1);
                    boolean stateMatches = MessageDigest.isEqual(
                            expectedStateHash.getBytes(StandardCharsets.UTF_8),
                            sha256(state).getBytes(StandardCharsets.UTF_8));
                    return stateMatches ? Mono.just(value.substring(0, sep)) : Mono.empty();
                });
    }

    static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
