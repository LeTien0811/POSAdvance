package com.posadvance.platform.common.utils;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

public final class EnumUtils {

    private EnumUtils() {
        // Chặn khởi tạo object
    }

    public static <E extends Enum<E>> Optional<E> fromNullable(Class<E> enumClass, String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return Optional.empty();
        }
        String normalized = rawValue.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(enumClass.getEnumConstants())
                .filter(e -> e.name().equals(normalized))
                .findFirst();
    }

    public static <E extends Enum<E>> E fromString(Class<E> enumClass, String rawValue) {
        return fromNullable(enumClass, rawValue)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported " + enumClass.getSimpleName() + ": " + rawValue));
    }

    public static <E extends Enum<E>> boolean isValid(Class<E> enumClass, String rawValue) {
        return fromNullable(enumClass, rawValue).isPresent();
    }
}
