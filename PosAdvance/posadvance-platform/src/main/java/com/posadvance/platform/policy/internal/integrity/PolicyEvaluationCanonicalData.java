package com.posadvance.platform.policy.internal.integrity;

import java.lang.reflect.InvocationTargetException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;

/** Versioned, typed, length-delimited encoding for origin seals and evaluation evidence.
 * This does NOT replace PolicySnapshotHasher or alter persisted contentHash semantics.
 */
public final class PolicyEvaluationCanonicalData {
    private PolicyEvaluationCanonicalData() { }

    public static byte[] encode(Object value) {
        StringBuilder out = new StringBuilder();
        append(out, value, 0);
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static String hash(Object value) {
        try {
            return "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encode(value)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public static void checkDecimal(BigDecimal value) {
        if (value == null || value.precision() > 24 || value.scale() > 8 || value.scale() < -16
                || (long) value.precision() - value.scale() > 16) {
            throw new IllegalArgumentException("INVALID_NUMERIC_INPUT: bounded decimal required");
        }
    }

    private static void token(StringBuilder out, String type, String value) {
        if (value.length() > 4096) throw new IllegalArgumentException("Canonical value too long");
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(value)) throw new IllegalArgumentException("Invalid canonical Unicode");
        out.append(type).append(value.length()).append(':').append(value).append(';');
        if (out.length() > 1_048_576) throw new IllegalArgumentException("Canonical payload too large");
    }

    private static void append(StringBuilder out, Object value, int depth) {
        if (depth > 32) throw new IllegalArgumentException("Canonical nesting too deep");
        if (value == null) { out.append("N;"); return; }
        if (value instanceof BigDecimal decimal) {
            checkDecimal(decimal);
            token(out, "D", decimal.stripTrailingZeros().toPlainString());
        } else if (value instanceof Boolean bool) {
            token(out, "B", bool.toString());
        } else if (value instanceof String text) {
            token(out, "S", text);
        } else if (value instanceof UUID || value instanceof Instant || value instanceof Enum<?>
                || value instanceof Integer || value instanceof Long) {
            token(out, value.getClass().getName(), value.toString());
        } else if (value instanceof Map<?, ?> map) {
            SortedMap<String, Object> sorted = new TreeMap<>();
            for (var entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String key)) throw new IllegalArgumentException("Canonical map keys must be strings");
                sorted.put(key, entry.getValue());
            }
            token(out, "M", Integer.toString(sorted.size()));
            sorted.forEach((key, item) -> { append(out, key, depth + 1); append(out, item, depth + 1); });
        } else if (value instanceof Set<?> set) {
            List<String> encoded = set.stream().map(item -> new String(encode(item), StandardCharsets.UTF_8)).sorted().toList();
            token(out, "T", Integer.toString(encoded.size()));
            for (String item : encoded) token(out, "E", item);
        } else if (value instanceof List<?> list) {
            token(out, "L", Integer.toString(list.size()));
            for (Object item : list) append(out, item, depth + 1);
        } else if (value.getClass().isRecord()
                && value.getClass().getPackageName().equals("com.posadvance.platform.policy.api.dto")) {
            token(out, "R", value.getClass().getName());
            for (var component : value.getClass().getRecordComponents()) {
                token(out, "F", component.getName());
                try {
                    append(out, component.getAccessor().invoke(value), depth + 1);
                } catch (IllegalAccessException | InvocationTargetException ex) {
                    throw new IllegalStateException("Cannot encode a policy API record", ex);
                }
            }
        } else {
            // No float/double, arbitrary Number, mutable formula DTO or user-defined expression.
            throw new IllegalArgumentException("Unsupported canonical value type");
        }
    }
}
