package com.posadvance.platform.membership.internal.namechange;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Backoff retry đồng bộ tên: 30s/2m/10m/30m/2h, jitter ±20%, trần 5 lượt.
 * Retry-After của Keycloak (429) thắng nếu lớn hơn, kẹp trần 2 giờ.
 */
final class NameChangeBackoffPolicy {

    static final int MAX_ATTEMPTS = 5;
    private static final long[] BASE_SECONDS = {30, 120, 600, 1800, 7200};
    private static final long CAP_SECONDS = 7200;

    private NameChangeBackoffPolicy() {
    }

    /** attemptNumber là số lượt vừa thất bại (1-based). */
    static Duration delayForAttempt(int attemptNumber, Long retryAfterSeconds) {
        int index = Math.min(Math.max(attemptNumber, 1), BASE_SECONDS.length) - 1;
        long base = BASE_SECONDS[index];
        long jittered = Math.round(base * ThreadLocalRandom.current().nextDouble(0.8, 1.2));
        long seconds = jittered;
        if (retryAfterSeconds != null) {
            seconds = Math.max(seconds, Math.min(retryAfterSeconds, CAP_SECONDS));
        }
        return Duration.ofSeconds(Math.max(1, seconds));
    }

    static boolean exhausted(int attemptNumber) {
        return attemptNumber >= MAX_ATTEMPTS;
    }
}
