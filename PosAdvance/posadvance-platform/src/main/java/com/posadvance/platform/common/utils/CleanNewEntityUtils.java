package com.posadvance.platform.common.utils;


public class CleanNewEntityUtils {

    public static String cleanField(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
    public static String checkFieldUpdate(String after, String before) {
        String trimmed = after == null ? "" : after.trim().replaceAll("\\s+", " ");
        return (trimmed.isEmpty() || trimmed.equals(before)) ? before : trimmed;
    }
}
