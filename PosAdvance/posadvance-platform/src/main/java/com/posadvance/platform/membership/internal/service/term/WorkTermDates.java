package com.posadvance.platform.membership.internal.service.term;

import java.math.BigInteger;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Tính mốc kỳ hạn theo múi giờ đã lưu cùng kỳ hạn. */
public final class WorkTermDates {
    private static final BigInteger NANOS_PER_SECOND = BigInteger.valueOf(1_000_000_000L);

    private WorkTermDates() {
    }

    public static Instant start(LocalDate date, String timeZoneId) {
        if (date == null || timeZoneId == null || timeZoneId.isBlank()) {
            throw new IllegalArgumentException("WORK_TERM_DATE_OR_TIME_ZONE_REQUIRED");
        }
        try {
            return date.atStartOfDay(ZoneId.of(timeZoneId)).toInstant();
        } catch (DateTimeException ex) {
            throw new IllegalArgumentException("WORK_TERM_TIME_ZONE_INVALID", ex);
        }
    }

    public static Instant end(LocalDate startDate, LocalDate endDate, String timeZoneId) {
        Instant start = start(startDate, timeZoneId);
        if (endDate == null) return null;
        if (!endDate.isAfter(startDate)) throw new IllegalArgumentException("WORK_TERM_DATE_RANGE_INVALID");
        Instant end = start(endDate, timeZoneId);
        if (!end.isAfter(start)) throw new IllegalArgumentException("WORK_TERM_DATE_RANGE_INVALID");
        return end;
    }

    private static BigInteger nanoseconds(Duration duration) {
        return BigInteger.valueOf(duration.getSeconds()).multiply(NANOS_PER_SECOND)
                .add(BigInteger.valueOf(duration.getNano()));
    }

    public static boolean renewalAllowed(LocalDate startDate, LocalDate endDate, String timeZoneId, Instant now) {
        if (now == null) throw new IllegalArgumentException("WORK_TERM_TIME_REQUIRED");
        Instant start = start(startDate, timeZoneId);
        Instant end = end(startDate, endDate, timeZoneId);
        if (end == null || now.isBefore(start)) return false;
        if (!now.isBefore(end)) return true;
        // Dùng số nguyên để so sánh chính xác 70%, kể cả khi kỳ hạn đi qua đổi giờ mùa hè.
        BigInteger elapsed = nanoseconds(Duration.between(start, now)).multiply(BigInteger.TEN);
        BigInteger threshold = nanoseconds(Duration.between(start, end)).multiply(BigInteger.valueOf(7));
        return elapsed.compareTo(threshold) >= 0;
    }
}
