package com.posadvance.platform.category.internal.utils;


import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

import com.posadvance.platform.category.api.enums.ScopeEnum;

public final class CategoryUtil {

    private static final Pattern DIACRITICS_PATTERN = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern NON_ALPHANUMERIC_PATTERN = Pattern.compile("[^A-Z0-9]");
    private static final Pattern NON_ALPHANUMERIC_OR_SPACE_PATTERN = Pattern.compile("[^A-Z0-9\\s]");
    private static final Pattern MULTI_WHITESPACE_PATTERN = Pattern.compile("\\s+");

    private static final int MAX_BASE_CODE_LENGTH = 32;
    private static final int MAX_TOTAL_CODE_LENGTH = 64;

    private static final String SYSTEM_PREFIX = "SYS_";
    private static final String MERCHANT_PREFIX = "MERCHANT_";



    public static String toBaseCode(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }

        String rawCleaned = extractBaseCode(input);

        String text = rawCleaned.replace('đ', 'd').replace('Đ', 'D');
        text = Normalizer.normalize(text, Normalizer.Form.NFD);
        text = DIACRITICS_PATTERN.matcher(text).replaceAll("");
        text = text.toUpperCase(Locale.ROOT);

        text = NON_ALPHANUMERIC_PATTERN.matcher(text).replaceAll("");

        if (text.length() > MAX_BASE_CODE_LENGTH) {
            text = text.substring(0, MAX_BASE_CODE_LENGTH);
        }

        return text;
    }

    public static String cleanIdentifier(String id) {
        if (id == null || id.isBlank()) {
            return "";
        }
        String upper = id.trim().toUpperCase(Locale.ROOT);
        return NON_ALPHANUMERIC_PATTERN.matcher(upper).replaceAll("");
    }

    public static String generateCode(String nameOrCode, ScopeEnum scope, String merchantId, String storeId) {
        if (nameOrCode == null || nameOrCode.isBlank()) {
            return "";
        }

        ScopeEnum effectiveScope = (scope != null) ? scope : ScopeEnum.MERCHANT;
        String baseCode = toBaseCode(nameOrCode);

        String generatedCode = switch (effectiveScope) {
            case SYSTEM -> formatSystemCode(baseCode, nameOrCode);
            case MERCHANT -> formatMerchantCode(baseCode, merchantId, nameOrCode);
        };

        if (generatedCode.length() > MAX_TOTAL_CODE_LENGTH) {
            return generatedCode.substring(0, MAX_TOTAL_CODE_LENGTH);
        }

        return generatedCode;
    }

    public static String generateCode(String nameOrCode, ScopeEnum scope, String merchantId) {
        return generateCode(nameOrCode, scope, merchantId, null);
    }

    private static String formatSystemCode(String baseCode, String rawInput) {
        String upper = rawInput.trim().toUpperCase(Locale.ROOT);
        if (upper.startsWith(SYSTEM_PREFIX)) {
            return upper;
        }
        return SYSTEM_PREFIX + baseCode;
    }

    private static String formatMerchantCode(String baseCode, String merchantId, String rawInput) {
        String cleanMerchant = cleanIdentifier(merchantId);
        String prefix = MERCHANT_PREFIX + cleanMerchant + "_";
        String upper = rawInput.trim().toUpperCase(Locale.ROOT);
        if (upper.startsWith(prefix)) {
            return upper;
        }
        return prefix + baseCode;
    }

    public static String extractBaseCode(String code) {
        if (code == null || code.isBlank()) {
            return "";
        }
        String upper = code.trim().toUpperCase(Locale.ROOT);

        if (upper.startsWith(SYSTEM_PREFIX)) {
            return upper.substring(SYSTEM_PREFIX.length());
        }

        if (upper.startsWith(MERCHANT_PREFIX)) {
            int secondUnderscore = upper.indexOf('_', MERCHANT_PREFIX.length());
            if (secondUnderscore > 0 && secondUnderscore < upper.length() - 1) {
                return upper.substring(secondUnderscore + 1);
            }
        }

        return upper;
    }

    public static String toSearchKeyword(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String s = text.replace('đ', 'd').replace('Đ', 'D');
        s = Normalizer.normalize(s, Normalizer.Form.NFD);
        s = DIACRITICS_PATTERN.matcher(s).replaceAll("");
        s = s.toUpperCase(Locale.ROOT);
        s = NON_ALPHANUMERIC_OR_SPACE_PATTERN.matcher(s).replaceAll(" ");
        s = MULTI_WHITESPACE_PATTERN.matcher(s.trim()).replaceAll(" ");
        return s.trim();
    }

    public static boolean matchesSearch(String name, String code, String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return true;
        }
        String normKeyword = toSearchKeyword(keyword);
        if (normKeyword.isBlank()) {
            return true;
        }

        String normName = toSearchKeyword(name);
        String upperCode = code != null ? code.toUpperCase(Locale.ROOT) : "";
        String cleanKeywordNoSpaces = normKeyword.replace(" ", "");

        return normName.contains(normKeyword)
                || upperCode.contains(cleanKeywordNoSpaces)
                || upperCode.contains(normKeyword);
    }
}
