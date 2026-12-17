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
    public static final String CHALLENGE_SESSION_KEY = "MOBILE_AUTH_CODE_CHALLENGE";
    private static final String KEY_PREFIX = "mobile-auth-code:";
    private static final Duration TTL = Duration.ofMinutes(2);
    private final ReactiveStringRedisTemplate redis;
    private final SecureRandom random = new SecureRandom();

    public MobileOneTimeCodeService(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    public static boolean isValidChallenge(String challenge) {
        // PKCE S256: base64url(SHA-256(verifier)) = 43 ký tự không padding.
        return challenge != null && challenge.matches("[A-Za-z0-9_-]{43}");
    }

    public Mono<String> issue(String sessionId, String state, String codeChallenge) {
        if (!isValidChallenge(codeChallenge)) {
            return Mono.empty();
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String value = sessionId + "|" + sha256(state) + "|" + codeChallenge;
        return redis.opsForValue().set(KEY_PREFIX + sha256(code), value, TTL).thenReturn(code);
    }

    /**
     * Trả sessionId nếu code còn hạn, chưa dùng, state khớp VÀ code_verifier
     * khớp code_challenge đã đăng ký lúc /start (PKCE S256 thật: kẻ chặn được
     * callback code nhưng không có verifier của app thì không đổi được phiên).
     * getAndDelete bảo đảm code bị tiêu huỷ cả khi verifier sai (chống dò).
     */
    public Mono<String> redeem(String code, String state, String codeVerifier) {
        if (code == null || code.isBlank() || state == null || state.isBlank()
                || codeVerifier == null || !codeVerifier.matches("[A-Za-z0-9._~-]{43,128}")) {
            return Mono.empty();
        }
        return redis.opsForValue().getAndDelete(KEY_PREFIX + sha256(code.trim()))
                .flatMap(value -> {
                    String[] parts = value.split("\\|", -1);
                    if (parts.length != 3) {
                        return Mono.empty();
                    }
                    boolean stateMatches = MessageDigest.isEqual(
                            parts[1].getBytes(StandardCharsets.UTF_8),
                            sha256(state).getBytes(StandardCharsets.UTF_8));
                    boolean verifierMatches = MessageDigest.isEqual(
                            parts[2].getBytes(StandardCharsets.UTF_8),
                            s256(codeVerifier).getBytes(StandardCharsets.UTF_8));
                    return stateMatches && verifierMatches ? Mono.just(parts[0]) : Mono.empty();
                });
    }

    static String s256(String verifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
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
