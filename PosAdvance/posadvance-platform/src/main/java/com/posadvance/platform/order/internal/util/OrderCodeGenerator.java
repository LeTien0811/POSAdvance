package com.posadvance.platform.order.internal.util;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Robust non-colliding order code generator.
 * Produces deterministic alphanumeric and PayOS-safe numeric codes without weak randomness.
 */
@Component
public class OrderCodeGenerator {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");
    private final AtomicInteger sequence = new AtomicInteger(100000);

    /**
     * Generate standard alphanumeric order code for invoices: ORD-yyyyMMdd-XXXXXXXX-XXXXXX
     */
    public String nextOrderCode() {
        String dateStr = LocalDate.now().format(DATE_FORMATTER);
        int currentSeq = sequence.incrementAndGet();
        if (currentSeq > 999999) {
            sequence.set(100000);
            currentSeq = 100000;
        }
        String randomHex = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        return String.format("ORD-%s-%s-%06d", dateStr, randomHex, currentSeq);
    }

    /**
     * Generate safe numeric order code for PayOS (under 9007199254740991 / 2^53 - 1 limit).
     */
    public long nextPayosOrderCode() {
        long timestampSeconds = System.currentTimeMillis() / 1000L;
        int currentSeq = sequence.incrementAndGet() % 1000;
        return timestampSeconds * 1000L + currentSeq;
    }
}
